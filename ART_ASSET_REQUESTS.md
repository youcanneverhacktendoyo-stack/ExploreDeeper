# Explore Deeper 外部 3D 资产需求

当前运行时场景已具备完整玩法、PBR 材质和无缝洞口结构，但入口遗迹仍由基础几何拼装。若要达到正式美术品质，请优先生成以下三项资产。全部使用米制、Y 轴向上、面向玩家方向为 +Z，导出 GLB 2.0。

## 1. 地表遗迹洞口总成（最高优先级）

- 文件名：`ruin_abyss_entrance.glb`
- 内容：不规则古代石砌洞口、破损地砖、连续洞壁内衬和半坍塌门架，四者必须是一套自然连接的结构。
- 整体包围盒：约 6.5 m 宽 × 3.2 m 高 × 6.0 m 深。
- 洞口中心：模型局部原点；开口直径 2.7–3.0 m，向下至少包含 3 m 深的完整内壁，任何俯视角都不能看到外部或穿帮缝。
- 构图：洞口偏在场景左侧；右侧保留约 3 m × 3 m 的完整站立平台；门架位于洞口后方，不要横跨玩家正前方视线。
- 轮廓：避免规则圆环和完整对称；石块大小随机 0.25–0.7 m，局部坍塌，有可信承重关系。
- 材质：湿润玄武岩/花岗岩，苔藓只集中在上表面和积水缝；禁止把青苔均匀铺满全部表面。
- UV：无明显拉伸或重复条纹；至少 2 套可实例化材质槽（湿岩、苔藓岩），可选第三槽位用于微弱符文。
- 贴图：2K BaseColor、NormalGL、ORM（AO/Roughness/Metallic）；符文如需发光，单独 Emissive 贴图。
- 预算：LOD0 ≤ 45k triangles，LOD1 ≤ 18k，LOD2 ≤ 6k；不含透明面；单张贴图不超过 2048²。
- 碰撞：提供简化碰撞子网格 `COLLIDER_Entrance`，只覆盖站立平台和洞缘，洞口中心保持贯通。
- 枢轴：模型原点位于洞口中心、地面高度 Y=0；所有变换冻结，scale=1。

## 2. 模块化天然洞壁套件

- 文件名：`cave_wall_kit.glb`
- 组件：直壁 3 款、内角 2 款、外角 2 款、洞顶 3 款、钟乳石簇 3 款、岩层过渡块 2 款。
- 单块参考尺寸：2–4 m；边缘必须可互相重叠 0.15 m，避免透缝。
- 造型：不规则岩层断面、侵蚀凹槽、潮湿低洼区域；不要球体或矩形块轮廓。
- 材质和预算：与入口总成共享同一套 PBR 图集；每块 LOD0 ≤ 8k triangles。
- 命名：`Wall_A_LOD0`、`Wall_A_LOD1` 等，枢轴位于底部中心。

## 3. 废弃矿井模块套件

- 文件名：`abandoned_mine_kit.glb`
- 组件：歪斜木梁门架 3 款、断裂轨道 2 款、吊灯 2 款、矿车 1 款、蒸汽管道 3 款、木平台边缘 3 款。
- 风格：潮湿、锈蚀、受压变形，不要整齐重复；木梁应有裂纹、铁箍和钉件。
- 材质：旧木、锈铁、灯罩玻璃三套材质；玻璃面积要小，避免大面积透明。
- 预算：整套可见实例在同一视野内控制在 70k triangles 以下；单件贴图 1K，图集最多 2K。
- 枢轴：门架底部中心；轨道模块在几何中心；矿车底盘中心。

## 交付格式

- 优先单个 `.glb`；也接受 `.gltf + .bin + textures/`。
- 贴图必须打包或使用相对路径，不接受绝对路径。
- 不要 Draco 压缩、骨骼、动画、碰撞脚本或引擎专用材质。
- 同时提供一张正视图、一张 45° 俯视图和一张洞内仰视图，便于在导入前检查遮缝。
- 资产需允许商业项目使用；请附来源和许可证。

## 可直接用于生成工具的提示词

> Realistic ancient subterranean ruin entrance for a standalone XR action game. A large irregular circular abyss opening is embedded naturally into a broken stone terrace, positioned on the left side of the composition, with a safe standing area on the right. The hole has a continuous 3-meter-deep rocky inner throat, layered overlapping masonry, collapsed asymmetric portal stones, wet basalt, restrained moss in cracks, subtle cyan rune inlays, believable structural damage, and no visible gaps from steep top-down viewing angles. No floating rocks, no perfect torus, no clean rectangular blocks, no sci-fi metal shell. Game-ready PBR, mobile VR optimized, watertight silhouette, 45k triangles maximum, 2K textures, Y-up, meters, origin at hole center on ground plane, export GLB 2.0.
