# 体验改进与运行验收

## 地心远征重做 — 2026-12-13

- 旧包真机上，准备阶段在约 4.2 秒内从起点漂到 Z = −8.12 m。待机时眼动把视线投影成满幅方向输入，控制器又执行了横移。重做后，准备阶段保持原位，界面按钮通过独立的启动请求交给固定入井路径；第一视角也取消了与实际落点相差 2 m 的偏移。落体、技能冲刺和落地缓冲皆在洞壁边界内处理。
- 无手柄时用左手捏住后朝落点看才移动，松开可自由观察，右手捏合仍可从准备阶段开始。前三秒倒数与井盖碎裂保留。第一块平台支持短暂停留，让玩家有时间找下一层的台面标灯。
- 场景撤掉飘浮球饰、光环、表层礼物以及不依附岩壁的旧门框；入口雪松放在岩石坪上。十处固定景观用嵌在地层里的结构区分，经过新景观时显示简短的发现提示。真正落在 720 m 地心台才完成探险并记录成绩。

## 雪松竖井体验改版 — 2026-12-13

以下为被地心远征重做部分替换的旧包记录。

- 参考 [PICO Vibe Lab 分享](https://www.bilibili.com/video/BV1icyPzPEQR/) 的公开预览帧，取其从日常场景发现空间入口、再观察井内景深的体验。点击「开始探险」后，资源就绪即播放 4.6 秒路灯与井环动画，再显示玩法 HUD；全程不劫持头显视角。玩家可用 UI「踏上井口」或原有输入开始三秒倒数。预览帧没有提供讲解音频。
- 第一视角在头显追踪空间渲染左右手和前臂，使用新鲜的手柄姿态或手部关节点；追踪暂缺时使用随头部朝向放置的手部预备姿态。第三视角继续使用现有骨骼角色。第一视角不再装载站在面前的旧身体模型。
- 删除 24 片飘雪和 8 个游离闪光实体，保留静态雪景、灯与节日装饰。远处陷阱只在移出近场时更新隐藏状态。精简并抬高下落 HUD，落点引导扩展至主路线；720 米地形、损伤、落地计分规则不变。
- 全局配乐改为 28.8 秒原创洞穴探索循环 `expedition_below.wav`（`tools/generate_expedition_music.py`）。洞穴空间音、语音倒数与音乐开关保留。
- 最终 APK SHA-256：`bc7d5ddd0e9c86752c028d3458f2d21fdde66945afef79275aa2606ff0801ced`。119 项 JVM 测试通过；SpatialUI 0 errors（6 项字号/生命周期提示）、SDK 实验 API 门禁通过、放置校验 0 violations（两项提示涉及独立追踪空间手模，已按位置合同复核）。内容校验通过 33 个 WAV，新配乐峰值约 0.63、无削波。

## 连续洞壁、背包与美术复查增量

- 当前 APK SHA-256：`dcea96f076120d7dde7a45cbcca5f379f8794d3bd9f5e22571b968d392613d4a`。`JAVA_HOME='/Applications/Android Studio Preview.app/Contents/jbr/Contents/Home' ./gradlew testDebugUnitTest assembleDebug`通过，**90 JVM tests / 0 failures / 0 errors / 0 skipped**；日志 `.scratch/continuous-cavern-gradle.log`。已安装到emulator-5554，记录 `.scratch/continuous-install-final.log`。原primer-cli JDK路径已失效，本次未清除AVD、存档或升级工具。
- 用户指出的竖向接缝来自独立矩形墙面的边界不匹配（离线测得约0.39–0.46米），而四墙本身形成直角。不是简单加暗色遮盖条：移除八段装饰模块的墙面，改为完整360°椭圆洞壁，五段24.32米壳近场循环，上下顶点/分析法线/整数UV周期连续；周向使用共享顶点。旧背景安全墙移到弧面以外，避免穿出新的岩壁。
- 八段地质装饰弯曲贴合洞壁，固定深度索引决定角度、高度和比例错位，不因池槽重新分配而跳动。预览发现冰架整齐排列及玄武岩像长针，进一步错开冰架、换成高低不同的断裂块柱；石英嵌入岩面，移除浅层孤立湿岩球。共同岩壁底层跨主题保持连续，雪帽/连根冰锥仅属于冰层装饰。
- 新建紧凑石墨/钢/黄铜双筒背包（约186KB），接入 `RocketEquipmentVisuals`，模型和四段低饱和外焰/暖色内芯一起挂在人身上，喷流从实际喷口发出并跟随人物姿态。替代旧世界空间双杆特效。修复护罩实体在ECS组件注册前写入而丢失的初始化问题。晶体道具改为连根六面柱，不再是悬空叠锥；冲刺道具统一双筒装备造型。
- Blender已实际查看背包/人物贴合三视图、七类道具三视图、八段动画24个采样，以及11处深度×四向的44张洞壁预览。洞壁汇总 `.scratch/runtime/continuous-cavern-offline/contact-0.png`、`contact-1.png`；独立图和 `evidence.json`同目录。背包/道具 `.scratch/runtime/art-review/`；动作 `.scratch/runtime/animation-oct30/animation-contact.png`。未发现原矩形立面接缝/直角边界或网格爆裂；循环装饰仍有重复感，这些是离线几何预览，不代表最终SDK灯光表现已通过。
- 内容校验通过，额外检查连续岩壳上下法线一致、边界几何匹配、三角面预算及双喷口装备PBR。SpatialUI：0 errors / 1既有生命周期warning（`.scratch/continuous-spatialui.log`）；放置源码：0 violations / 1已复核第一人称深度advisory（`.scratch/continuous-placement.json`）。

### 最新运行证据与未完成验收

- `.scratch/runtime/continuous-final-rocket.jsonl`有独立requestId的真实应用输入反馈：开始下落、首个有效落地/金币，3.4米/130分/3生命。随后物理时间停在0.8000001秒、截图仍显示较早的0米画面，最终新遥测停止。没有达到火箭发动或护罩发动，不能宣称新版已完整跑通。`.scratch/continuous-final-rocket.log`保留失败，不把截屏调用成功视为画面验收成功。
- 强制重新启动后的 `.scratch/continuous-final-scene.log`四向深层预览及 `.scratch/continuous-final-rocket-no-capture.log`无截图跑局也没有获得新遥测。模拟器主机日志 `.scratch/guardian-software-renderer.log`持续包含 `VK_ERROR_INITIALIZATION_FAILED` / `XPC_ERROR_CONNECTION_INTERRUPTED`；已观察到渲染/执行停滞，但未证明是应用崩溃或仅主机问题，需继续定位。不能用旧包的成功跑局掩盖本包阻断。
- 新背包喷流、护罩实体初始化修复、连续洞壁的SDK画面、失败定格仍需重新取得可靠运行帧；真人手柄、真机帧时间/触觉/舒适度和主观听感仍未验收。调试冻结/深层预览不改变计分，但不是完整玩法或性能测试。**下面全部为历史包记录。**

## 较早金币护罩与冰层增量（历史）

- 当时 APK SHA-256：`5499c8cbaf8c55ee508a0cc7e68d1fb0530addafd0a48b6f9a9c7dee6fc7e8cf`。完整构建通过，**87 JVM tests / 0 failures / 0 errors / 0 skipped**；日志 `.scratch/guardian-build.log`。SpatialUI 0 errors / 1 既有生命周期 warning；放置门禁 0 violations / 1 已复核第一人称 advisory。
- 尾焰改为十段复用双束收尖蓝色喷流，移除橙色环绕碎球。新 ROCKET_DIVE 骨骼动画收臂稳定腿部；DEATH 改成一次性屈膝收势，FAILED 整体俯仰/摇晃归零。17 骨骼/8段动画的24个离线采样检查无爆裂；不等于运行时特效已验收。
- 七类 Blender 道具新增黄铜金币；每个主台阶都有金币，跟随移动支撑，支撑破碎后不可拾取。金币只充能、不额外刷分；同帧多个触碰道具全部结算，修复金币/能量芯互相漏拾。首次拾取有类型/效果/按键指引，HUD可在局内切换技能。
- 攒6枚金币按 Grip释放8秒护罩，薄线三轴轮廓不使用实心球遮挡视野。护罩阻挡五类陷阱、不消耗一次性护盾；失足仍扣生命、生命耗尽仍失败。新增覆盖不足资源、单次消耗、过期、全部危险类型、致命漏接、移动金币、同帧拾取及独立护罩音效的回归测试。
- 冰层移除提前散落的独立冰锥/冰片；同一水平环只有一个主题，相邻垂直环交叠。离线预览另发现随机 seed旋转把岩架/雪帽变成斜刀状；改为一致水平朝向，冰锥根部埋入岩架，并移除独立长冰条。冻结岩面色图降饱和、不再绘制正弦白色花纹。144槽环境池最多18个激活，侧面模块朝内并延伸到前后墙角。
- 八个环境 GLB、七类道具、纵井/八片盖、17骨骼/8动画、25个无裁切48kHz WAV通过 `tools/validate_game_content.py`。源文件包括 `artifacts/pickup-artwork.blend`、`artifacts/environment-artwork.blend`。

### 运行证据与边界

- `.scratch/runtime/guardian-final-run.jsonl` / `.scratch/guardian-final-run.log`：较早增量包 `bd7572c8b7b70e2b7837c5d7131bf5993bbbe1cf3c23074180e31b1161724356`，含最终金币/护罩规则，但尚不含后续冰架姿态修复/调试暂停。自然收集6枚，20.4米发动，计时8秒，期间生命/受伤保持不变，12次有效落地达到40.800003米；过期后再碰危险耗尽最后生命并重试。不能当作最终包视觉验收或通关。
- PID3037实际加载17骨骼与全部8段原生动画。截图有合成器延迟，`skill-started.png`落后于遥测，未可靠显示护罩；不能据此宣称护罩/双喷流美术已通过。新增 DUMP权限保护、仅 Debug的 `freezeRun`，供 `--freeze-skill-capture`暂停物理取帧；暂停截图不是连续玩法性能证据。
- 环境恢复保留AVD/存档、不清数据。CLI启动多次超时；模拟器日志含主机 `VK_ERROR_INITIALIZATION_FAILED` / `XPC_ERROR_CONNECTION_INTERRUPTED`。原始记录 `.scratch/guardian-emulator-restart.log`、`.scratch/guardian-software-renderer.log`。较早包30秒观察无崩溃不等于最终包稳定性验收。
- 最终包已构建/安装；双喷流/护罩取帧、失败定格和四向冰层边界检查需与较早版本证据分开。头显舒适度、听感、触觉/轻跳、长时帧时间仍未验证。**以下为历史包记录，不代表最终包已全部验收。**

## 较早版本历史复盘

本次已完成完整构建、安装启动、模拟器输入帧游玩和 Blender 资产接入。之前的沙箱阻断记录不再代表当前状态。以下区分真实物理跑局、仅调试画面预览和仍未验证的硬件能力。

## 入口与开始过渡

- 原入口实际是横向隧道。通过本机 Blender 将开口转为 glTF +Y，移除 7,734 个底部封面，保留内嵌材质，输出约 2.7 MB 的 `vertical_ruin_well.glb`。原约 31 MB 文件保留但不再在启动时加载。
- 入口仍位于 `(-1.65, 0, -2.15)`，缩放 4.15、井唇 Y=0.10；第一主平台与入口 X/Z 对齐。
- READY → ENTERING（0.85 秒走上井盖）→ COUNTDOWN（三秒）→ FALLING。倒数期间 HUD 显示大号 3/2/1，同步触发中文朗读；八片石盖轻微震裂后分散下落。重试重新倒数，不提前计分或伤害。
- 过渡使用墙钟时间，不依赖低帧率模拟器的物理 dt；动态日志的倒数区间为 **2.957 秒**。画面采样及渲染延迟不能当成毫秒级音画同步测量。

## 角色、声音与场景

- Blender 为第三人称原模型绑定 **17 骨骼**，导出 **7 段原生动画**：IDLE、RUN、JUMP_START、FALL_LOOP、LAND、HIT、DEATH。导出检查无未加权顶点；主线程动画播放器混合切换，ECS 保持跟随和整体姿态所有权。第三人称脚底与地面重新对齐，不强制俯仰 HMD。
- 短反馈改成预加载 SoundPool，修复反复创建空间音频代理时的失败。环境、速度风声、附近陷阱仍为空间长期音源；陷阱循环保留安静间隔。新增拾取、井盖破裂、火箭下钻和中文倒数；24 个 WAV 均为 48kHz 单声道，波形无裁切且首尾平滑。
- `ExploreAudio` 日志证明 COUNT_THREE/TWO/ONE、COVER_BREAK、DIVE、LAND 事件加载完成且返回非零播放流；这不是主观听感或真机音画同步验收。仍有非致命 MediaPlayer/AudioExt 警告，未宣称全音频链路无警告。
- 八个 Blender 地质模块覆盖沉积岩、冰窟、矿井、玄武岩裂谷、花岗岩、遗迹、地核环和深渊。使用派生 1K 地质色图、真实法线/粗糙度；八个 GLB 合计约 **6.14 MB**，每模块少于 6,000 三角形。
- 环境池共 96 槽，最多 12 激活，按四面墙/三个垂直层拼接；主题有重叠过渡。修正提前出现的矿井木梁，保留 720 米连续岩石底层。重复纹理和模块化墙面仍可见，不将其称为专业美术终稿。
- 源文件：`artifacts/explorer-skinned-animation.blend`、`artifacts/environment-artwork.blend`、`artifacts/vertical-well.blend`。生成脚本分别为 `tools/rig_explorer_blender.py`、`tools/build_environment_blender.py`、`tools/build_vertical_entrance_blender.py`，需要 Blender Python，非普通 Python 直接执行；已有绑定场景不应重复运行角色脚本。

## 技能与实测发现修复

- 每第三个主路线静止平台放一枚能量电池，最多储存 9 枚，Grip 消耗 3 枚发动准备页选定技能；不足时保持已有空中冲刺。
- 火箭下钻选择至少 24 米以下的有效主平台，连续飞行并自动横向引导；层间穿梭选择第四个更深主平台，跳过前面三个。标准下钻速度 12m/s，舒缓模式 8m/s；技能期间保护，目标不可用不扣能量，超时恢复普通漏接规则。
- 自由落体不加分，只有合法目标落地结算；跳过的平台不伪造落地或连击。修复快速下降穿过道具的漏拾：采用扫掠线段检测。
- 移动平台落地缓冲期间同步携带人物，落地碎石跟随当前平台中心；复用平台的功能标记按真实平台类型重设，避免槽位残留错误提示。道具采用小面积色彩提示的 PBR 组合件，技能尾焰复用十个粒子。
- HUD 保留明确离线/本机榜单、当前玩家与最近对手、局内反馈与阶段引导；成绩缓存避免逐帧读取存档。

## 运行证据

| 验证 | 文件 | 结果及边界 |
| --- | --- | --- |
| 完整 Gradle | `.scratch/experience-final-build.log` / `app/build/test-results/testDebugUnitTest/` | 69 tests，0 failures/errors/skipped；APK 构建成功 |
| 内容检查 | `.scratch/game-content-validation.json` | 纵向井口、8 井盖片、8 模块、17 骨骼/7 动画、24 WAV |
| SpatialUI | `.scratch/experience-final-spatialui.log` | PASS：0 errors、1 既有 collectAsState 生命周期 warning |
| 放置门禁 | `.scratch/runtime/experience-final-placement.json` | PASS：0 violations、1 已复核第一人称身体深度 advisory |
| 双视角连续游玩/失败重试 | `.scratch/runtime/playtest-final-third-person.jsonl` | 前一中间构建：814 样本，16 落地、54.4 米、2,590 分，切换双视角并测试失足/失败/重试；不包含最终入口/技能全部改动 |
| 新入口倒数/采集 | `.scratch/runtime/playtest-vertical-entry-rocket-v2.jsonl` | 动态倒数约 2.957 秒；自然采集 5 枚电池、15 次落地，51.00 米 |
| 火箭实际激活 | `.scratch/runtime/playtest-rocket-activation.jsonl` | 从 51.00 米到目标平台 23 的 78.20 米；耗 3 枚电池，落地后才变为 2,930 分；该中间构建尚未包含最终尾焰/PBR 道具外观 |
| 最新层间穿梭 | `.scratch/runtime/playtest-final-layer-skip.jsonl` | 最新 APK：自然采集、耗 3 枚电池，越过三个主平台后在平台 12 落地；9 次有效落地、40.80 米、1,625 分、2 生命、1 次伤害 |
| 深层场景/倒数 UI | `.scratch/runtime/final-scene-review/review-evidence.json` | 30/120/200/300/400/500/600/690 米及三个倒数姿态，实际检查截图；仅调试预览，前后成绩/落地次数不变，不是通关 |
| 最终进程观察 | `.scratch/final-runtime-stability.log` / `.scratch/runtime/final-exit-info.txt` | PID 22044 的 30 秒窗口未检测到崩溃；退出历史没有显示最新进程的新 ANR，不等于长时稳定性 |
| 交付准备界面 | `.scratch/final-ready-stability.log` / `.scratch/runtime/final-ready-state.json` | 重启后 PID 32156 进入 RESUMED，30 秒无崩溃；第一人称 READY、0 分、3 生命，调试预览已清除 |

最终 APK：`app/build/outputs/apk/debug/app-debug.apk`；SHA-256：`58de6b20e8b4556ac65c883dbd07b3efd1e5b8bf5abc1f8356e55a55aebdae4a`。

本次启动中曾于 21:26 观察到一次实际 ANR：主线程在批量注册子树时卡于 SpatialViewContent.addEntity。已改为先注册空根节点、分批添加子实体并主动让出主线程，减少平台标记实体和启动入口解析尺寸。原始追踪保留在 `.scratch/runtime/entry-anr-trace.txt`；后续启动与上述游玩未复现，但仍应真机冷启动验收。

最后重启时 CLI 首次启动报告没有创建进程（`.scratch/final-ready-start.log`）；ADB 重试等待也返回 timeout，但随后确认进程 32156 已实际创建、Activity RESUMED、场景与 READY 遥测可用。该启动等待/工具超时仍是需关注的模拟器问题，不将其隐去或解释成已证明的应用崩溃。最新退出历史 `.scratch/runtime/final-ready-exit-info.txt` 未显示新 ANR。交付画面为 `.scratch/runtime/final-ready-first-person.png`；`.scratch/runtime/final-ready-third-person-countdown.png` 是新进程的固定倒数姿态预览，不代表实际三秒计时。

## 复现与验证边界

```bash
export JAVA_HOME=<your JDK 17 home>   # 例如 /Library/Java/JavaVirtualMachines/jdk-17.jdk/Contents/Home
./gradlew testDebugUnitTest assembleDebug
python3 tools/validate_game_content.py
pico-cli app install app/build/outputs/apk/debug/app-debug.apk --device emulator-5554 --replace
pico-cli app watch-crash com.picoxr.exploredeeper --device emulator-5554 \
  --start --activity .platform.LaunchActivity --monitor-timeout 30
python3 tools/playtest_runtime.py --device-capture --skill LAYER_SKIP \
  --stop-after-skill --steps 1000 --out .scratch/runtime/retest-layer-skip.jsonl
```

- 环境为 Spatial SDK 6.1.9、PICO Emulator 6.1.0、CLI/插件 0.5.0；未声称远端版本最新。模拟器保留原 AVD/存档，无清空数据。
- 模拟器 HMD 可用但报告手柄 DEVICE_NOT_SUPPORTED。游玩脚本通过仅 Debug、DUMP 权限保护的广播注入真实 `PlayerInputFrame` 结构，保留 HMD 姿态，实际运行控制器物理/碰撞/计分；**不是实体手柄测试**。脚本当前使用本机 ADB 路径，换机器需调整。
- 深层截图和固定倒数姿态只是视觉预览，不能证明已完成 720 米、实际倒数时序或音频播放。普通黑色/过期截图不能当场景证据；模拟器合成器低帧率可能令截图落后于遥测。
- 本机模拟器约 4–6 FPS，物理 dt 有上限；真实墙钟游玩慢于游戏时间。必须在 PICO 头显验收帧时间、冷启动、手柄命中、轻跳、触觉、音效听感和长时舒适度。
- 中文倒数来自本机 macOS Tingting，未确认外部分发权；发布前核查条款或替换为授权真人录音，详见 `THIRD_PARTY_ASSETS.md`。
- 网络好友/全服排行榜仍为服务端对接接口；本次不将内置离线对手包装成真人。
