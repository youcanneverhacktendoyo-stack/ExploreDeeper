package com.picoxr.exploredeeper.game

/** Physical depth is the common clock for rock geometry, bounced light and sound. */
object GeologicalPassage {
    const val SEGMENT_METRES = 24.32f
    const val SEGMENT_COUNT = 31
    val boundaries = listOf(80f, 160f, 250f, 360f, 460f, 560f, 660f)
    val halfWidths = listOf(19f, 22f, 25f, 26f, 22f, 24f, 25f)

    data class Blend(val upper: CaveTheme, val lower: CaveTheme, val fraction: Float) {
        fun weight(theme: CaveTheme): Float = when (theme) {
            upper -> if (upper == lower) 1f else 1f - fraction
            lower -> fraction
            else -> 0f
        }
    }

    fun at(depth: Float): Blend {
        val themes = CaveTheme.entries
        for (i in boundaries.indices) {
            val center = boundaries[i]
            val half = halfWidths[i]
            if (depth < center - half) return Blend(themes[i], themes[i], 0f)
            if (depth <= center + half) {
                val t = ((depth - center + half) / (2f * half)).coerceIn(0f, 1f)
                return Blend(themes[i], themes[i + 1], t * t * (3f - 2f * t))
            }
        }
        return Blend(themes.last(), themes.last(), 0f)
    }

    fun chapterName(theme: CaveTheme): String = when (theme) {
        CaveTheme.SEDIMENTARY_CAVERNS -> "含水石灰岩"
        CaveTheme.FROZEN_PERMAFROST -> "积冰支洞"
        CaveTheme.ABANDONED_MINE -> "废弃矿井"
        CaveTheme.LAVA_RIFT -> "玄武岩裂谷"
        CaveTheme.GRANITE_MANTLE -> "花岗岩断层"
        CaveTheme.ANCIENT_RUINS -> "地下遗迹"
        CaveTheme.CORE_ANOMALY -> "地热导井"
        CaveTheme.INFINITE_ABYSS -> "深部岩室"
    }
}
