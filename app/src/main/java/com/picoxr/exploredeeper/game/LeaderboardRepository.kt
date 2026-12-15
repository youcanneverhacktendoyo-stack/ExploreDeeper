package com.picoxr.exploredeeper.game

import android.content.Context

data class ScoreRecord(
    val nickname: String,
    val maximumDepth: Int,
    val score: Int,
    val inputMode: JumpInputMode,
    val timestampMillis: Long,
    val courseSeed: Long,
    val verified: Boolean,
    val pendingUpload: Boolean,
    val userId: String = "",
    val avatarUrl: String = "",
)

interface LeaderboardRepository {
    fun submit(record: ScoreRecord)
    fun localTop(limit: Int = 10): List<ScoreRecord>
    fun pendingUploads(): List<ScoreRecord>
    /** Clears the pending flag after a confirmed server upload; the row stays in the local board. */
    fun markUploaded(timestampMillis: Long)
}

interface OnlineLeaderboardAdapter {
    fun upload(record: ScoreRecord): Result<Unit>
    fun globalTop(limit: Int): Result<List<ScoreRecord>>
}

object ScoreIntegrityValidator {
    fun validate(state: FallingRunState, elapsedSeconds: Float): Boolean {
        if (!state.maximumDepth.isFinite() || !elapsedSeconds.isFinite() || elapsedSeconds <= 0f) return false
        val depthRate = state.maximumDepth / elapsedSeconds
        return state.maximumDepth >= 0f && state.score >= 0 && depthRate <= 14f && state.safeLandings <= elapsedSeconds * 8f + 2f
    }
}

class PreferencesLeaderboardRepository(context: Context) : LeaderboardRepository {
    private val preferences = context.getSharedPreferences("explore_deeper_leaderboard", Context.MODE_PRIVATE)

    override fun submit(record: ScoreRecord) {
        val all = (read() + record).sortedByDescending { it.score }.take(50)
        preferences.edit().putString(KEY, all.joinToString("\n", transform = ::encode)).apply()
    }

    override fun localTop(limit: Int): List<ScoreRecord> = read().sortedByDescending { it.score }.take(limit)

    override fun pendingUploads(): List<ScoreRecord> = read().filter { it.pendingUpload }

    override fun markUploaded(timestampMillis: Long) {
        val updated = read().map {
            if (it.timestampMillis == timestampMillis) it.copy(pendingUpload = false) else it
        }
        preferences.edit().putString(KEY, updated.joinToString("\n", transform = ::encode)).apply()
    }

    private fun read(): List<ScoreRecord> = preferences.getString(KEY, null)
        ?.lineSequence()?.mapNotNull(::decode)?.toList().orEmpty()

    private fun encode(value: ScoreRecord) = listOf(
        value.userId.replace("|", ""), value.nickname.replace("|", ""), value.avatarUrl.replace("|", ""), value.maximumDepth, value.score, value.inputMode.name,
        value.timestampMillis, value.courseSeed, value.verified, value.pendingUpload,
    ).joinToString("|")

    private fun decode(line: String): ScoreRecord? = runCatching {
        val p = line.split('|')
        if (p.size >= 10) {
            ScoreRecord(nickname = p[1], maximumDepth = p[3].toInt(), score = p[4].toInt(), inputMode = JumpInputMode.valueOf(p[5]), timestampMillis = p[6].toLong(), courseSeed = p[7].toLong(), verified = p[8].toBoolean(), pendingUpload = p[9].toBoolean(), userId = p[0], avatarUrl = p[2])
        } else {
            // scores_v1 compatibility: older rows had no account id or avatar.
            ScoreRecord(nickname = p[0], maximumDepth = p[1].toInt(), score = p[2].toInt(), inputMode = JumpInputMode.valueOf(p[3]), timestampMillis = p[4].toLong(), courseSeed = p[5].toLong(), verified = p[6].toBoolean(), pendingUpload = p[7].toBoolean())
        }
    }.getOrNull()

    private companion object { const val KEY = "scores_v1" }
}
