package com.picoxr.exploredeeper.game

/** Singular sights on the descent; location, geometry and narration share this table. */
enum class ExpeditionLandmark(val depth: Float, val azimuth: Float, val label: String, val detail: String) {
    LANTERN_LEDGE(12f, 153f, "最后一盏井灯", "井壁散开了，下面是天然岩洞"),
    CALCITE_GALLERY(40f, 207f, "钟乳石长廊", "水沿岩层滴落，在这里留下石帘"),
    ICEFALL(83f, 160f, "蓝冰瀑", "旧水道冻在了岩壁上"),
    MINE_HOIST(172f, 207f, "废弃升降井", "绞车停了，铁轨仍通往更深处"),
    MAGMA_SEAM(264f, 219f, "熔岩裂谷", "热光从错开的岩层之间透出"),
    QUARTZ_FAULT(374f, 147f, "石英断层", "两片岩壁沿断层挤在一起"),
    BURIED_ARCHIVE(474f, 202f, "埋藏的石门", "岩缝里还留着人工砌成的拱门"),
    CORE_CONDUIT(576f, 152f, "地热导井", "旧管道埋进岩层，指向地心"),
    BLACK_CHAMBER(668f, 222f, "黑岩穹室", "下方是最后一段裂隙"),
    CORE(719f, 169f, "地心观测台", "在最后一座平台落地，完成探险"),
}
