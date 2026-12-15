package com.picoxr.exploredeeper.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertSame
import org.junit.Test

class RunUiBridgeTest {
    @Test
    fun failedRunPersistsNewBestAndExposesRetryGate() {
        val store = MemoryBestDepthStore(12)
        val bridge = RunUiBridge(store)
        val config = FallingRunConfig(failureDelaySeconds = 2f)

        bridge.publish(
            FallingRunState(phase = RunPhase.FAILED, maximumDepth = 18.9f, phaseSeconds = 2f),
            config,
        )

        assertEquals(18, bridge.state.value.bestDepthMeters)
        assertEquals(1, store.writeCount)
        assertTrue(bridge.state.value.canRetry)

        bridge.publish(
            FallingRunState(phase = RunPhase.FAILED, maximumDepth = 18.9f, phaseSeconds = 2.1f),
            config,
        )
        assertEquals(1, store.writeCount)
    }

    @Test
    fun retryRequestIsConsumedOnlyOnce() {
        val bridge = RunUiBridge(MemoryBestDepthStore())

        bridge.requestRetry()

        assertTrue(bridge.consumeRetryRequest())
        assertFalse(bridge.consumeRetryRequest())
    }

    @Test
    fun cameraModeChangeIsImmediatelyVisibleToSimulationAndHud() {
        val bridge = RunUiBridge(MemoryBestDepthStore())
        val thirdPerson = bridge.settings().copy(cameraMode = CameraMode.THIRD_PERSON)

        bridge.updateSettings(thirdPerson)

        assertEquals(CameraMode.THIRD_PERSON, bridge.settings().cameraMode)
        assertEquals(CameraMode.THIRD_PERSON, bridge.state.value.settings.cameraMode)
    }

    @Test
    fun skeletalMotionFromEcsIsPublishedForMainThreadPlayback() {
        val bridge = RunUiBridge(MemoryBestDepthStore())
        bridge.publish(FallingRunState(phase = RunPhase.FALLING), FallingRunConfig(), AvatarMotion.FALL_LOOP)
        assertEquals(AvatarMotion.FALL_LOOP, bridge.state.value.avatarMotion)
        bridge.publish(FallingRunState(phase = RunPhase.LANDING_BUFFER), FallingRunConfig(), AvatarMotion.LAND)
        assertEquals(AvatarMotion.LAND, bridge.state.value.avatarMotion)
    }

    @Test
    fun liveCompetitionAlwaysIncludesCurrentRunAndComputesChaseGap() {
        val bridge = RunUiBridge(MemoryBestDepthStore())

        bridge.publish(FallingRunState(phase = RunPhase.FALLING, maximumDepth = 125f, score = 3300), FallingRunConfig())

        val state = bridge.state.value
        assertTrue(state.competitionStandings.any { it.isCurrentRun })
        assertEquals(4, state.currentRank)
        assertEquals(1801, state.pointsToNextRank)
    }

    @Test
    fun hudKeepsPlayerAndNearestRivalVisibleEvenAtTheBottom() {
        val bridge = RunUiBridge(MemoryBestDepthStore())
        bridge.publish(FallingRunState(phase = RunPhase.FALLING), FallingRunConfig())

        val visible = bridge.state.value.visibleCompetitionStandings
        assertEquals(5, visible.size)
        assertTrue(visible.any { it.isCurrentRun && it.rank == 6 })
        assertTrue(visible.any { it.rank == 5 })
        assertEquals("离线挑战者榜", bridge.state.value.competitionLabel)
    }

    @Test
    fun hudKeepsPlayerVisibleWithManyLocalRecords() {
        val repository = MemoryLeaderboardRepository((1..12).map { scoreRecord(it * 100) })
        val bridge = RunUiBridge(MemoryBestDepthStore(), repository)
        bridge.publish(FallingRunState(phase = RunPhase.FALLING), FallingRunConfig())

        val state = bridge.state.value
        assertEquals("本机纪录榜", state.competitionLabel)
        assertEquals(13, state.currentRank)
        assertTrue(state.visibleCompetitionStandings.any { it.rank == 12 })
        assertTrue(state.visibleCompetitionStandings.any { it.isCurrentRun })
        assertEquals(5, state.visibleCompetitionStandings.size)
    }

    @Test
    fun leaderboardIsReadOnlyAtInitializationAndAfterNewFailure() {
        val repository = MemoryLeaderboardRepository()
        val bridge = RunUiBridge(MemoryBestDepthStore(), repository)
        val config = FallingRunConfig()
        bridge.publish(FallingRunState(phase = RunPhase.FALLING), config)
        val competition = bridge.state.value.competitionStandings
        repeat(120) {
            bridge.publish(FallingRunState(phase = RunPhase.FALLING, elapsedSeconds = it / 60f), config)
        }
        assertEquals(1, repository.readCount)
        assertSame(competition, bridge.state.value.competitionStandings)

        val failed = FallingRunState(phase = RunPhase.FAILED, score = 250, maximumDepth = 18f, elapsedSeconds = 3f)
        bridge.publish(failed, config)
        bridge.publish(failed.copy(phaseSeconds = 0.5f), config)

        assertEquals(2, repository.readCount)
        assertEquals(1, repository.records.size)
        assertEquals(250, bridge.state.value.localTopScores.single().score)
        assertEquals("本机纪录榜", bridge.state.value.competitionLabel)
    }

    @Test
    fun recordSubmittedCallbackFiresOncePerFailure() {
        val repository = MemoryLeaderboardRepository()
        var submissions = 0
        val bridge = RunUiBridge(
            MemoryBestDepthStore(),
            repository,
            onRecordSubmitted = { submissions += 1 },
        )
        val config = FallingRunConfig()
        val failed = FallingRunState(phase = RunPhase.FAILED, score = 420, maximumDepth = 22f, elapsedSeconds = 4f)

        bridge.publish(failed, config)
        bridge.publish(failed.copy(phaseSeconds = 0.5f), config)

        assertEquals(1, submissions)
        assertTrue(repository.pendingUploads().single().pendingUpload)
    }

    @Test
    fun centeredLandingFeedbackExpiresWithoutRepeating() {
        val bridge = RunUiBridge(MemoryBestDepthStore())
        val config = FallingRunConfig()
        bridge.publish(FallingRunState(phase = RunPhase.FALLING, elapsedSeconds = 1f), config)
        val landing = FallingRunState(
            phase = RunPhase.LANDING_BUFFER, elapsedSeconds = 2f,
            safeLandings = 1, lastLandingWasCentered = true,
        )
        bridge.publish(landing, config)
        assertEquals(RunFeedback.CENTERED_LANDING, bridge.state.value.feedback)
        bridge.publish(landing.copy(elapsedSeconds = 2.5f), config)
        assertEquals(RunFeedback.CENTERED_LANDING, bridge.state.value.feedback)
        bridge.publish(landing.copy(elapsedSeconds = 4f), config)
        assertEquals(RunFeedback.NONE, bridge.state.value.feedback)
    }

    @Test
    fun damageFeedbackTakesPriorityOverLandingInTheSameFrame() {
        val bridge = RunUiBridge(MemoryBestDepthStore())
        val config = FallingRunConfig()
        bridge.publish(FallingRunState(phase = RunPhase.FALLING, elapsedSeconds = 1f), config)
        bridge.publish(
            FallingRunState(phase = RunPhase.LANDING_BUFFER, elapsedSeconds = 2f, safeLandings = 1, damageHits = 1, lives = 2),
            config,
        )
        assertEquals(RunFeedback.DAMAGE, bridge.state.value.feedback)
    }

    @Test
    fun shieldAndRopeHaveDistinctFeedback() {
        val bridge = RunUiBridge(MemoryBestDepthStore())
        val config = FallingRunConfig()
        val initial = FallingRunState(phase = RunPhase.FALLING, elapsedSeconds = 1f, shieldCharges = 1, safetyRopeCharges = 1)
        bridge.publish(initial, config)
        bridge.publish(initial.copy(elapsedSeconds = 2f, shieldCharges = 0), config)
        assertEquals(RunFeedback.SHIELD_BLOCKED, bridge.state.value.feedback)
        bridge.publish(initial.copy(elapsedSeconds = 3f, shieldCharges = 0, safetyRopeCharges = 0), config)
        assertEquals(RunFeedback.ROPE_RESCUE, bridge.state.value.feedback)
    }

    @Test
    fun retryClearsOldFeedbackAndGuidanceExplainsTheLandingRule() {
        val bridge = RunUiBridge(MemoryBestDepthStore())
        val config = FallingRunConfig()
        bridge.publish(FallingRunState(phase = RunPhase.FALLING), config)
        bridge.publish(FallingRunState(phase = RunPhase.FAILED, damageHits = 1), config)
        assertEquals(RunFeedback.DAMAGE, bridge.state.value.feedback)
        bridge.publish(FallingRunState(phase = RunPhase.FALLING), config)
        assertEquals(RunFeedback.NONE, bridge.state.value.feedback)
        assertTrue(bridge.state.value.guidanceMessage.contains("连续不操作"))
        bridge.publish(FallingRunState(phase = RunPhase.READY), config)
        assertTrue(bridge.state.value.guidanceMessage.contains("走进井口站定 3 秒"))
    }

    private fun scoreRecord(score: Int) = ScoreRecord(
        nickname = "测试探险者", maximumDepth = score / 10, score = score,
        inputMode = JumpInputMode.BUTTON, timestampMillis = 0L, courseSeed = 1L,
        verified = true, pendingUpload = false,
    )

    private class MemoryLeaderboardRepository(initial: List<ScoreRecord> = emptyList()) : LeaderboardRepository {
        val records = initial.toMutableList()
        var readCount = 0
            private set

        override fun submit(record: ScoreRecord) { records += record }

        override fun localTop(limit: Int): List<ScoreRecord> {
            readCount += 1
            return records.sortedByDescending { it.score }.take(limit)
        }

        override fun pendingUploads(): List<ScoreRecord> = records.filter { it.pendingUpload }

        var markedUploaded: MutableList<Long> = mutableListOf()
            private set

        override fun markUploaded(timestampMillis: Long) {
            markedUploaded += timestampMillis
        }
    }

    private class MemoryBestDepthStore(initial: Int = 0) : BestDepthStore {
        private var best = initial
        private var bestScore = 0
        var writeCount = 0
            private set

        override fun readDepth(): Int = best

        override fun readScore(): Int = bestScore

        override fun saveIfHigher(depthMeters: Int, score: Int): Pair<Int, Int> {
            if (depthMeters > best) {
                best = depthMeters
                writeCount += 1
            }
            bestScore = maxOf(bestScore, score)
            return best to bestScore
        }
    }
}
