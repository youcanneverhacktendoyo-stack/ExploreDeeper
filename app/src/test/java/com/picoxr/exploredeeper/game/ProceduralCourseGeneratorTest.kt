package com.picoxr.exploredeeper.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProceduralCourseGeneratorTest {
    @Test fun generatedRoutesArePassableAcrossSeeds() {
        val generator = ProceduralCourseGenerator(maxDepthMeters = 720)
        repeat(50) { seed ->
            val course = generator.generate(seed.toLong())
            assertTrue("seed=$seed", generator.validate(course).isPassable)
            assertTrue(course.platforms.last().baseCenter.y <= -700f)
        }
    }

    @Test fun sameSeedIsDeterministic() {
        val generator = ProceduralCourseGenerator(maxDepthMeters = 220)
        assertEquals(generator.generate(42).platforms, generator.generate(42).platforms)
    }

    @Test fun containsMilestonesThemesGameplayAndPickups() {
        val course = ProceduralCourseGenerator(maxDepthMeters = 720).generate(7)
        assertTrue(course.safeLayerDepths.containsAll(listOf(100, 200, 300, 400, 500, 600, 700)))
        assertTrue(CaveTheme.entries.all { theme -> course.platforms.any { it.theme == theme } })
        assertTrue(PlatformKind.entries.all { kind -> course.platforms.any { it.kind == kind } })
        assertTrue(HazardKind.entries.all { kind -> course.hazards.any { it.kind == kind } })
        // Hearts are spawned dynamically on resting decks, never baked into the catalogue.
        assertTrue(PickupKind.entries.filter { it != PickupKind.HEART }
            .all { kind -> course.pickups.any { it.kind == kind } })
        assertTrue(course.platforms.any { it.riskTier > 0 })
    }

    @Test fun eachDepthLayerOffersTwoToFourLandingsAndMostLayersMove() {
        val course = ProceduralCourseGenerator(maxDepthMeters = 360).generate(17)
        val layers = course.platforms.groupBy { kotlin.math.round(-it.baseCenter.y / 3.4f).toInt() }
        assertTrue(layers.values.all { it.size in 2..4 })
        assertTrue(layers.values.any { it.size >= 3 })
        assertTrue(course.platforms.count { it.movementAmplitude > 0f } > course.platforms.size / 2)
    }

    @Test fun primaryRouteRequiresHorizontalDecisionsInsteadOfVerticalAutoplay() {
        val course = ProceduralCourseGenerator(maxDepthMeters = 220).generate(31)
        val primary = course.platforms.filter { it.id < ProceduralCourseGenerator.BONUS_ID_BASE }
        val meaningfulShifts = primary.zipWithNext().count { (a, b) ->
            kotlin.math.abs(a.baseCenter.x - b.baseCenter.x) > minOf(a.halfWidth, b.halfWidth) * 0.75f
        }
        assertTrue(meaningfulShifts > primary.size * 3 / 4)
    }

    @Test fun movingPlatformsUseLongReadableSweepsInsteadOfRapidReversals() {
        val course = ProceduralCourseGenerator(maxDepthMeters = 720).generate(23)
        val moving = course.platforms.filter { it.movementAmplitude > 0f }

        assertTrue(moving.isNotEmpty())
        moving.forEach { platform ->
            val secondsBetweenReflections = platform.movementAmplitude * 2f / platform.movementSpeed
            assertTrue("platform=${platform.id}, leg=$secondsBetweenReflections", secondsBetweenReflections >= 3.8f)
            val leftEdge = platform.baseCenter.x - platform.movementAmplitude - platform.halfWidth
            val rightEdge = platform.baseCenter.x + platform.movementAmplitude + platform.halfWidth
            assertTrue("platform=${platform.id}, left=$leftEdge", leftEdge >= ProceduralCourseGenerator.SHAFT_INNER_MIN_X - 0.001f)
            assertTrue("platform=${platform.id}, right=$rightEdge", rightEdge <= ProceduralCourseGenerator.SHAFT_INNER_MAX_X + 0.001f)
        }
    }

    @Test fun sameLayerPlatformsHaveSeparatedDepthLanes() {
        val course = ProceduralCourseGenerator(maxDepthMeters = 360).generate(29)
        val layers = course.platforms.groupBy { kotlin.math.round(-it.baseCenter.y / 3.4f).toInt() }

        layers.values.forEach { layer ->
            layer.forEachIndexed { index, left ->
                layer.drop(index + 1).forEach { right ->
                    val clearZ = kotlin.math.abs(left.baseCenter.z - right.baseCenter.z) - left.halfDepth - right.halfDepth
                    assertTrue("layer=${layer.first().baseCenter.y}, ${left.id}/${right.id}, clearZ=$clearZ", clearZ >= 0f)
                }
            }
        }
    }

    @Test fun integrityValidatorRejectsImpossibleDepthGrowth() {
        assertTrue(ScoreIntegrityValidator.validate(FallingRunState(maximumDepth = 100f, score = 1000), 20f))
        assertTrue(!ScoreIntegrityValidator.validate(FallingRunState(maximumDepth = 500f, score = 5000), 10f))
    }

    @Test fun themeBiasDrivesEveryThirdRoutinePickup() {
        assertEquals(PickupKind.AIR_DASH, ProceduralCourseGenerator.routinePickupKind(CaveTheme.FROZEN_PERMAFROST, 0))
        assertEquals(PickupKind.TIME_SLOW, ProceduralCourseGenerator.routinePickupKind(CaveTheme.FROZEN_PERMAFROST, 1))
        assertEquals(PickupKind.AIR_DASH, ProceduralCourseGenerator.routinePickupKind(CaveTheme.FROZEN_PERMAFROST, 3))
        assertEquals(PickupKind.AIR_DASH, ProceduralCourseGenerator.routinePickupKind(CaveTheme.GRANITE_MANTLE, 3))
        assertEquals(PickupKind.SAFETY_ROPE, ProceduralCourseGenerator.routinePickupKind(CaveTheme.INFINITE_ABYSS, 6))
        assertEquals(PickupKind.SHIELD, ProceduralCourseGenerator.routinePickupKind(CaveTheme.SEDIMENTARY_CAVERNS, 5))
    }

    @Test fun routinePickupsNeverReplacePlatformAnchoredEnergyOrCoins() {
        val course = ProceduralCourseGenerator().generate()
        // Routine slots use small sequential ids; platform rewards sit in the 200k/300k ranges.
        val routine = course.pickups.filter { it.id < 100_000 }
        assertTrue(routine.isNotEmpty())
        assertTrue(routine.none { it.kind == PickupKind.ENERGY_CELL || it.kind == PickupKind.GOLD_COIN })
    }

    @Test fun followsGeologicalDepthOrderAndBuildsEnvironmentalDamageZones() {
        val generator = ProceduralCourseGenerator(maxDepthMeters = 720)
        assertEquals(CaveTheme.SEDIMENTARY_CAVERNS, generator.themeAt(40f))
        assertEquals(CaveTheme.FROZEN_PERMAFROST, generator.themeAt(100f))
        assertEquals(CaveTheme.ABANDONED_MINE, generator.themeAt(200f))
        assertEquals(CaveTheme.LAVA_RIFT, generator.themeAt(300f))
        assertEquals(CaveTheme.GRANITE_MANTLE, generator.themeAt(400f))
        assertEquals(CaveTheme.ANCIENT_RUINS, generator.themeAt(500f))
        assertEquals(CaveTheme.CORE_ANOMALY, generator.themeAt(600f))
        assertEquals(CaveTheme.INFINITE_ABYSS, generator.themeAt(700f))

        val hazards = generator.generate(9).hazards
        assertTrue(hazards.any { it.kind == HazardKind.FROST_FIELD && it.theme == CaveTheme.FROZEN_PERMAFROST })
        assertTrue(hazards.any { it.kind == HazardKind.LAVA_POOL && it.theme == CaveTheme.LAVA_RIFT })
    }
}
