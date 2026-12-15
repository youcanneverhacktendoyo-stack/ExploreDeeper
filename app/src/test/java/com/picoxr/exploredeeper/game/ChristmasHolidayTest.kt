package com.picoxr.exploredeeper.game

import com.picoxr.exploredeeper.motion.MotionVector3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChristmasHolidayTest {
    @Test
    fun grottoIsFullyDressedAtTheLipAndFadesBeforeTheSecondBiome() {
        assertEquals(1f, ChristmasHoliday.weight(0f), 0f)
        assertEquals(1f, ChristmasHoliday.weight(ChristmasHoliday.FULL_DEPTH), 0f)
        assertTrue(ChristmasHoliday.weight(46f) in 0.05f..0.95f)
        assertEquals(0f, ChristmasHoliday.weight(ChristmasHoliday.DEPTH_LIMIT), 0f)
        assertEquals(0f, ChristmasHoliday.weight(120f), 0f)
        assertTrue(ChristmasHoliday.isActive(57.9f))
        assertTrue(!ChristmasHoliday.isActive(58f))
    }

    @Test
    fun guideChoosesTheNearestPrimaryLandingAndSkipsBrokenOnes() {
        val platforms = listOf(
            RunPlatform(1, MotionVector3(-1.65f, -3.4f, -2.15f), 1f, 1f, CaveTheme.SEDIMENTARY_CAVERNS),
            RunPlatform(2, MotionVector3(0f, -6.8f, -2.15f), 1f, 1f, CaveTheme.SEDIMENTARY_CAVERNS),
            RunPlatform(3, MotionVector3(1f, -10.2f, -2.15f), 1f, 1f, CaveTheme.SEDIMENTARY_CAVERNS),
            RunPlatform(ProceduralCourseGenerator.BONUS_ID_BASE + 1, MotionVector3(2f, -5f, -2f), 1f, 1f,
                CaveTheme.SEDIMENTARY_CAVERNS),
        )
        assertEquals(1, ChristmasHoliday.guidePlatform(platforms, 0f)?.id)
        assertEquals(2, ChristmasHoliday.guidePlatform(platforms, 4f)?.id)
        assertEquals(3, ChristmasHoliday.guidePlatform(platforms, 4f, setOf(2))?.id)
        assertNull(ChristmasHoliday.guidePlatform(platforms, 12f))
        assertNotNull(ChristmasHoliday.guidePlatform(platforms, 0f, emptySet()))
    }

    @Test
    fun seasonalLabelStartsAtTheEntranceAndEndsBeforeTheFrozenBand() {
        assertTrue(ChristmasHoliday.labelDepth(0f))
        assertTrue(ChristmasHoliday.labelDepth(67.9f))
        assertTrue(!ChristmasHoliday.labelDepth(68f))
        assertEquals("圣诞奇境 · 雪松竖井", ChristmasHoliday.DISPLAY_NAME)
    }
}
