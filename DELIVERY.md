# Explore Deeper — 交付清单

## 可安装产物

- Debug APK：`app/build/outputs/apk/debug/app-debug.apk`
- 包名：`com.picoxr.exploredeeper`
- 启动 Activity：`.platform.LaunchActivity`
- SHA-256：`b8c0fd7ee2bbb2119d44dd6136fc5236db53a1b9ba0b1f34d46023a55ea8217e`

## 已执行门禁

- `testDebugUnitTest assembleDebug`：通过；共 39 项测试，新增八段地质顺序、冻土/岩浆伤害区和局内实时排名覆盖。
- SpatialUI design-style verifier：通过，0 errors；仅有 `collectAsStateWithLifecycle` 建议项。
- Scene placement source gate：通过，0 violations，2 advisories；均为已审阅的第一人称身体/玩家高度深度契约提示。
- PICO Emulator 6.1.0 安装：通过。
- Full Stage 启动：Activity 为 `RESUMED`、`visible=true`、focused。
- 2026-09-24 最新玩法、PBR 机关、双视角与空间预警音版本已覆盖安装；应用 Activity 保持 `topResumedActivity`，最终 PID `26496` 存活。
- 对象池最终版本 Crash watch：重新启动后的 PID `26086` 连续 20 秒无崩溃；旧版 18:26 的一次启动 ANR 已定位并修复，之后没有新增 ANR。
- 应用日志：未发现应用侧 `setEntityVisibility` 线程违规、Fatal Exception 或 AndroidRuntime 崩溃。
- 最新视觉证据：`.scratch/runtime/final-camera-hazards-audio.png`（正前方启动构图）与 `.scratch/runtime/final-first-person-legs.png`（低头/侧看时的精简腿部提示）。Crash buffer 为空；模拟器自由相机移动到 Full Stage 环境壳边缘时可能叠加系统客厅，这不是应用的场景内容。
- 正式角色版本已于 2026-09-24 重新覆盖安装：PID `3235`，Activity 为 `RESUMED` 且 focused，20 秒 crash watch 无崩溃。新截图 `.scratch/runtime/formal-player-models-start.png` 确认正式第一人称身体、环境和 HUD 正常加载，无黑屏或缺材质。
- 地质扩展、环境伤害、第三人称动作与实时榜版本已再次覆盖安装：PID `3117`，Activity 为 `RESUMED`，20 秒 crash watch 无崩溃；截图 `.scratch/runtime/geology-live-leaderboard-start.png` 确认准备页挑战者榜正常显示。

## 视觉修复结果

- 启动后使用不透明游戏环境壳，系统卧室/Home 场景不再透出。
- 玩家出生于遗迹平台，洞口位于左前方。
- 入口已替换为混元 3D 正式 GLB（31 MB）；其 3 张纹理内嵌在单个 GLB 中。运行时使用外层定位 Entity，保留模型内部导出旋转，并按实测包围盒将井口唇边对齐地表。
- HUD 已从普通 Compose 叠层迁移为 SpatialView `AttachmentPanel`，位置和尺度以米制空间坐标固定。
- 湿岩、木材、金属已使用本地 PBR 纹理；入口加入 Poly Haven CC0 glTF 岩石。
- 每层现在有 2–4 个落点，多数非安全层平台会移动并在边界反向；落地有池化爆散效果，顶部得分以六位数字实时刷新。
- 井道和平台活动范围再次扩大：主/支路线横向跨度增加，同层支线分布到独立 Z 通道；移动平台完整扫掠约 1.36–3 米，边界到边界至少约 3.8 秒，解决短距离高频反复碰撞。
- 自由落体不再直接计入最大深度；需要成功落地才能银行化深度与分数。连续无操作自动落地不会持续生效，漏接平台达到终端下落条件会扣命并回最近安全点，生命耗尽才结算。
- 尖刺、摆锤和喷火机关已从裸色基础体升级为岩石底座、锈蚀金属机械件和小面积预警标记的 PBR 组合体。短促提示音改为 2.4–3.2 秒带安静间隔的空间循环，减少机械重复感。
- 准备页提供第一/第三人称切换。第一人称已加载正式无头探险者身体，第三人称已加载正式完整探险者，并采用不强制旋转 HMD 的高位跟随构图。生产 GLB 使用 2K 内嵌纹理，原始 4K 文件已备份到项目 `.scratch/assets/player-originals/`。
- 第三人称正式网格已拆分为可独立驱动的头躯干、双臂和双腿关节层，ECS 动作图包含 Idle、Run、JumpStart、FallLoop、Land、Hit、Death。它不是蒙皮骨骼动画，但已摆脱整模缩放/倾斜的临时表现，并保留未来替换骨骼动画 GLB 的状态接口。
- 排行榜已接入 PICO Platform Account 昵称、头像和 Open UID，API 不可用时使用稳定游客身份；旧 `Explorer` 存档兼容为“本机旧纪录”。
- Android 与 PICO 3D 启动图标已替换为遗迹井口、地层和岩浆深渊主题。
- 深度主题扩展为沉积岩、永冻层、矿井、火山岩浆、花岗岩地幔、遗迹、地核异常和无限深渊；冻伤区与岩浆池会实际扣血，而不是纯装饰。
- HUD 在准备、跑局和结算阶段展示本局与挑战者排名。无服务端凭据时使用本地历史和内置挑战者镜像；全服/好友榜仍通过适配层接入。
- 全 720 米玩法数据保留，画面改为每主题 18 个、合计 108 个近场平台槽位，避免初始化上千 Entity 导致 ANR，并保证跨主题时平台材质正确切换。
- 修复下降后的平台“纯色色块”：删除覆盖大部分落点的单色顶板；所有深层主题平台主体改用岩石、木材或金属 PBR，主题色只保留在小面积提示。
- 移除四条边框形成的方形色环：改成不闭合的安全刻痕、移动折线、碎裂纹与弹跳符文，功能仍可辨识但不再像悬浮 UI。
- 废除六段整墙直接换材质的实现。井壁现在保持连续岩石 PBR 基底，并用互相重叠的矿井构件、熔岩裂纹、遗迹扶壁、地核碎片和异界岩块构成 40–56 米渐进过渡带；100 米地标门也改为 PBR 主体配小面积光带。
- 地表洞口已改到玩家左前方；双层交错石圈、连续井壁和岩齿覆盖原地面拼接缝，右侧保留安全准备区。
- 入口风声、洞穴滴水、深层低频和矿井木构声使用独立空间声源与衰减半径，替代单一环境循环。
- 最新有效模拟器视觉证据：`.scratch/runtime/platform-pbr-trim-start.png`；正式 GLB 纹理和入口地表已显示。方形色环/渐进过渡版本冷启动后 Activity 为 `RESUMED`，最新错误日志未发现应用侧 `FATAL EXCEPTION`、资源加载失败、OOM 或新 ANR。模拟器键盘无法模拟 PICO Controller A/X，深层跑局的最终动态画面仍需实体手柄或真机复核。
- 正式入口/洞壁/矿井模型制作规范见 `ART_ASSET_REQUESTS.md`。

## 仍需目标硬件验收

- 扩大平台空间与正式角色版本已经在 `emulator-5554` 覆盖安装并完成冷启动检查。APK 构建、37 项 JVM 测试、资源打包检查和 20 秒 crash watch 均已通过。
- 正式角色的初始尺度、轴向与枢轴已按离线包围盒接入，但第一人称遮挡和第三人称跟随构图仍需模拟器手柄或实体头显动态校准。

- PICO 实机帧率与热稳定性，需要 Perfetto/PICO perf trace；模拟器不能证明一体机 GPU 帧预算。
- 手柄触觉、真实轻跳识别、空间音频方向和坐姿人体工学必须在实体头显上确认。
- PICO CLI 无法通过二维点击可靠操作 SpatialUI 或注入 PICO Controller A/X，因此第一/第三人称实际切换和深层动态构图需用模拟器手柄或实体头显复核。
- 脚部追踪与在线排行榜为可替换适配接口，需具体硬件型号、权限和服务端凭据后接入。
- Spatial Editor 的生成式模型服务缺少 API Key，因此交付使用可离线重现的 CC0 PBR/模型资源，来源记录于 `THIRD_PARTY_ASSETS.md`。
