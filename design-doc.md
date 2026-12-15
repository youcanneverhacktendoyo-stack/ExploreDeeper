# Spatial App Design Doc — Explore Deeper

## 1 · Frame

**Subject** — 面向 PICO 一体机的第一人称纵向动作闯关游戏。MVP 聚焦地表遗迹、岩层洞穴与废弃矿井，以程序化关卡块形成可重复的持续下降挑战。

**Viewer & context** — 戴着 6DoF 头显、持双手柄的单人玩家，可站姿或坐姿游玩；核心操作发生在身体前方和下方的舒适视野内，不要求真实位移。

**The single job** — 在持续下落中读懂下一处落点与机关节奏，用有限空中修正刷新最深纪录。

**Spatial justification**

| Core task | Affordance | Why spatial beats flat | 2D counterfactual |
| --- | --- | --- | --- |
| 判断落点 | depth, distance, scale | 平台高差、洞壁尺度与落点接近直接形成身体可感的纵深判断 | 2D 画面用透视缩放和高度尺模拟，但无法提供头部视差 |
| 空中修正 | motion, body, direction | 头部朝向、双手柄和空间音频共同建立运动方向与危险方位 | 2D 用摇杆与屏幕箭头表达，方向感更抽象 |
| 识别机关 | position, time | 机关的真实位置、运动轨迹和方向性预警声可在到达前被感知 | 2D 依赖 HUD 图标、屏幕边缘提示和时间条 |
| 刷新纪录 | depth, scale | 旧纪录成为横贯洞壁的实体地层环，穿越即是空间事件 | 2D 只显示数字或进度条，成就感与场景割裂 |

**Assumptions**

| Assumption | Confidence | What changes if wrong |
| --- | --- | --- |
| Kotlin PICO Spatial SDK Stage 可作为目标运行容器 | high | 若当前模板 API 不支持所需 locomotion，则保留纯逻辑内核并调整运行适配层 |
| 单次落差通过短暂平台缓冲分段，不做无限自由落体 | high | 若必须连续自由落体，将强化速度上限与舒适遮罩 |
| 视觉素材首版可用 Editor 基础几何和可替换材质表达 | medium | 若生成/编辑器不可用，视觉场景会形成明确 blocker，而不伪装成最终资产 |
| 体感轻跳仅作为可选输入，主按键完整可玩 | high | 无变化；这是 MVP 的无障碍底线 |

## 2 · Explore — alternatives

**Direction generation** — subagent-per-direction (parallel)。三个隔离上下文分别探索单一深渊 Stage、焦点与上下文分层、Shared/Mixed 门户过渡，避免方案相互收敛。

### Direction A — 深渊之瞳

单一垂直 Full Space Stage，洞口和深渊是唯一主视觉；不设持久浮窗。签名元素是洞壁“纪录地层环”。风险是无 HUD 时辨识度与持续下落眩晕。

### Direction B — 层析坠落

以当前落点为焦点、后续 2–3 层为弱化上下文，并用“层析落点影”表达预测趋势和横向惯性。风险是预测过强会替玩家决策，预测偏差又会破坏公平感。

### Direction C — 深渊气闸

由 Shared/Mixed 地表勘探站经机械虹膜门户进入 Full Space；安全设置与进入仪式更明确。风险是空间模式切换、黑屏和追踪跳变增加首局与重试复杂度。

**Decision matrix**

| Direction | Task efficiency | Spatial value | PICO comfort | Domain fit | Risk | Distinctiveness |
| --- | --- | --- | --- | --- | --- | --- |
| A | high | very high | medium | very high | sustained motion | very high |
| B | high | high | high | high | assist trust | high |
| C | medium | high | high at entry | high | mode transition | very high |

**Chosen: A — 深渊之瞳** — 它让落点、机关、深度纪录都成为同一世界中的空间事实，且用一个 Stage 完成准备、游玩、失败和重试，最符合 MVP 的快速闭环。吸收 B 的“层析落点影”作为可关闭的趋势提示，不提供精确自动瞄准。

**Rejected** — B 若作为整体方向会把精通从判断轨迹变成追随预测；C 的门户切换很有仪式感，但对 MVP 增加不必要的空间状态迁移和失败恢复风险。

## 3 · Plan

### Visual tokens

| `ColorScheme` role | Exact hex or explicit Vibrant inheritance | Used for |
| --- | --- | --- |
| `fillPrimary` | inherit SpatialUI Vibrant fillPrimary | HUD 内层状态底 |
| `fillSecondary` | inherit SpatialUI Vibrant fillSecondary | 设置分组与次级容器 |
| `fillTertiary` | inherit SpatialUI Vibrant fillTertiary | 非活动信息 |
| `fillLight` | inherit SpatialUI Vibrant fillLight | 高亮浮层 |
| `labelPrimaryLight` | #FFF3D2 | 深色危险面上的主要文字 |
| `labelPrimary` | inherit SpatialUI Vibrant labelPrimary | 常规主要文字 |
| `labelSecondary` | inherit SpatialUI Vibrant labelSecondary | 辅助说明 |
| `labelTertiary` | inherit SpatialUI Vibrant labelTertiary | 弱化上下文 |
| `labelQuaternary` | inherit SpatialUI Vibrant labelQuaternary | 禁用状态 |
| `lightenHover` | inherit SpatialUI Vibrant lightenHover | 悬停 |
| `lightenPressed` | inherit SpatialUI Vibrant lightenPressed | 按下 |
| `error` | #FF5A47 | 致命危险与错误 |
| `alert` | #FFB23E | 机关预警 |
| `passable` | #68D6A3 | 安全落点与已确认状态 |
| `interaction` | #55C7E8 | 可交互与趋势提示 |
| `dividerLine` | #66747A | 内部边界线 |

**Brand / decorative tokens outside `ColorScheme`**

| Token name | Exact hex | Used for |
| --- | --- | --- |
| `DepthRift` | #B79CFF | 纪录地层环与破纪录粒子 |
| `RockColdGlow` | #74A8B5 | 岩层洞穴冷光植物 |
| `MineAmber` | #D88B3A | 矿灯、机械运动提示 |

**Semantic colors**

| Status | Design color / role | Redundant cue | UI label |
| --- | --- | --- | --- |
| 安全 | passable | 连续圆环轮廓 | 安全落点 |
| 预警 | alert | 脉冲三角与方向性启动声 | 机关启动 |
| 致命 | error | 断裂叉形纹理 | 致命危险 |
| 纪录 | DepthRift | 横贯洞壁的完整地层环 | 个人最佳 |

**Type** — 数字深度使用几何无衬线 display；中文说明使用系统无衬线 body，映射 `display/headline/title/body/label`，正文不低于 14 dp。

**Materials / depth** — Stage 世界以湿岩、旧木与锈蚀金属为主；HUD 仅在准备、暂停、设置、结算状态使用 `Material.Regular` 空间玻璃，局内常驻信息为克制的世界附着层。内层卡片使用 fill 角色，不覆盖根玻璃。

**Glass premise** — 所有 2D 面板以 SpatialUI Vibrant + system `Material.Regular` 为根，不自绘不透明根背景。

### Signature element

“纪录地层环”：个人最佳深度是一圈贯穿洞壁的紫白发光裂痕。接近时空间音频收束，穿越时整圈向下崩解；周边 UI 保持安静，让这一刻成为唯一强强调。

### Surface sizing

| Window / surface | Type | Content | Default | Min | Max |
| --- | --- | --- | --- | --- | --- |
| 游戏世界 | Stage Full | 地表入口、程序化深渊与两主题 | room scale | room scale | room scale |
| 准备/设置面板 | Stage attachment Planar | 开始、输入与舒适度 | 960×620 dp | 720×480 dp | 1280×720 dp |
| 结算面板 | Stage attachment Planar | 深度、得分、纪录差与重试 | 880×560 dp | 720×460 dp | 1120×680 dp |
| 局内 HUD | Stage attachment Planar | 深度、生命、连击、道具 | 760×96 dp | 640×88 dp | 920×112 dp |

### Layout

单一主焦点始终是视线下方 15°–35° 的下一处落点。局内 HUD 只占上缘中央，任何时刻不超过四组常驻信息；机关预警优先由世界光、形与空间音频承担。

```
       [深度 · 生命 · 连击 · 道具]  <- 极简上缘 HUD

              洞壁 / 纪录地层环
          ┌───────────────┐
          │   当前落点影   │          <- 主焦点
          └───────────────┘
       弱化的后续平台 / 机关预警
                 ↓
               深渊

准备: [标题/安全提示] [输入模式] [舒适度] [开始挑战]
结算: [最大深度 + 得分] [统计] [再次挑战] [返回地表]
```

### State graph

| State | Primary task | Primary focus | Components | Data deps | Entry/exit |
| --- | --- | --- | --- | --- | --- |
| SurfaceReady | 完成安全确认并开始 | 洞口与开始操作 | 标题、安全提示、输入模式、舒适度、开始按钮 | settings, best score | 启动进入；开始转 Tutorial |
| Tutorial | 学会移动、跳跃与落点语义 | 首个安全平台与趋势影 | Coachmark、跳过、教学检查点 | input events | 完成/跳过转 Descent |
| Descent | 判断落点并下降 | 当前可达平台 | HUD、世界预警、平台与陷阱 | run state, chunks | 生命耗尽/坠落转 Result |
| Paused | 安全冻结或主动暂停 | 恢复与舒适选项 | 暂停面板、设置 | tracking, settings | 恢复转 Descent；退出转 SurfaceReady |
| Result | 读懂成绩并立即重试 | 最大深度与差值 | 统计、重试、返回 | run result, local best | 重试转 Tutorial/Descent；返回转 SurfaceReady |
| DataUnavailable | 本地成绩读取失败时仍可玩 | 可恢复说明 | Snackbar、默认纪录 | repository error | 确认后回原状态 |

| Transition | From → To | Trigger | Explicit confirm? |
| --- | --- | --- | --- |
| 开始挑战 | SurfaceReady → Tutorial | `sui-button` click-action | yes, 玩家主动开始 |
| 教学完成 | Tutorial → Descent | 三个检查点完成 | no |
| 跳过教学 | Tutorial → Descent | `sui-button` click-action | no |
| 暂停 | Descent → Paused | 系统/菜单键或追踪丢失 | no |
| 恢复 | Paused → Descent | `sui-button` click-action | yes |
| 失败 | Descent → Result | 致命坠落或生命归零 | no，2 秒内 |
| 再次挑战 | Result → Descent | `sui-button` click-action | yes |
| 返回地表 | Result/Paused → SurfaceReady | `sui-button` 后确认对话框 | yes, `sui-alert-dialog` |

### Components

**Depth HUD** — 服务实时风险判断；数据源 `RunState`; 正常显示深度/生命/连击/道具，缺失道具显示“—”，数据错误冻结上次有效值。

**Input & Comfort Controls** — 服务站/坐姿和无真实跳跃选择；数据源 `SettingsRepository`; `SegmentControl` 选输入模式，`Switch` 控制平滑转向/体感，`Slider` 调节视野收缩强度。

**Tutorial Coachmark** — 服务首次理解移动、跳跃、安全轮廓；数据源 `TutorialProgress`; 完成后不再强制出现。

**Run Result** — 服务理解本局表现并重试；数据源 `ScoreCalculator` 与 `BestScoreRepository`; 有新纪录、普通结果、存档失败三种状态。

**World Warning Language** — 服务提前识别危险；数据源 trap state；采用高对比颜色 + 形状 + 空间音频三重信号，是无对应 SpatialUI 的领域 3D 表达。

### SpatialUI Web component map

| Planned element | SpatialUI tag | API checked in | Public event/state | Custom fallback reason |
| --- | --- | --- | --- | --- |
| 开始/跳过/恢复/重试 | `sui-button` | `assets/spatialui-web/js/button.js` | `click-action`, disabled | n/a |
| 输入模式 | `sui-segment-control` | `assets/spatialui-web/js/segment-control.js` | `select`, selected-index | n/a |
| 舒适开关 | `sui-switch` | `assets/spatialui-web/js/switch.js` | `checked-change`, checked | n/a |
| 视野收缩强度 | `sui-slider` | `assets/spatialui-web/js/slider.js` | `value-change`, value | n/a |
| 教学提示 | `sui-coachmark` | `assets/spatialui-web/js/dialogs.js` | visible/hidden | n/a |
| 返回确认 | `sui-alert-dialog` | `assets/spatialui-web/js/dialogs.js` | `dismiss-request`, hidden | n/a |
| 存档错误 | `sui-snackbar-host` | `assets/spatialui-web/js/feedback.js` | `show()`, `dismiss()` | n/a |
| 世界内 HUD 文本 | `sui-text` | `assets/spatialui-web/js/text.js` | variant | n/a |
| 落点影/地层环/陷阱预警 | custom 3D world content | n/a | ECS state | 领域特定空间可视化，无标准 2D 控件对应 |

## 4 · Critique (before build)

**Generic-default simulation** — 常见结果会是黑底青色 HUD、悬浮卡片墙和大量箭头。

**Where the plan risked that default, and what I changed.** — 删除局内持久菜单与仪表盘；把纪录、危险和安全信息放回洞壁、平台轮廓和空间声音；主题色来自湿岩冷光、矿灯琥珀和裂隙紫，而非单一霓虹青。

| Check | Pass? | Evidence |
| --- | --- | --- |
| ≥3 real alternatives with rejection reasons | yes | 三种不同空间状态、IA 与风险，并记录淘汰原因 |
| Every core task has a 2D counterfactual | yes | §1 四项核心任务逐项对比 |
| Form/scale follows spatial justification | yes | 深度、方向、运动均直接要求 Full Space Stage |
| Every window/surface size internally validated | yes | 面板尺寸在合法范围，命中目标≥56dp，核心落点在 65°×40° 内 |
| Attachments justified vs None/in-place | yes | 仅准备/暂停/结算需要附件；局内信息尽量世界化 |
| Domain-swap test | yes | 地层环、落点影、纵向视域和机关预警不能直接换成其他领域 |
| Every core component has data source + task | yes | §3 Components |
| All 16 ColorScheme roles explicitly defined | yes | §3 Visual tokens |
| Every standard control maps to SpatialUI Web | yes | §3 component map |
| Single primary focus / clear decision | yes | 下一处落点始终是唯一主焦点 |

## 5 · Build — coverage manifest

| # | Kind | From design doc | Implemented in preview.html |
| --- | --- | --- | --- |
| 1 | state | SurfaceReady | `#state-ready` |
| 2 | state | Tutorial | `#state-tutorial` |
| 3 | state | Descent | `#state-descent` |
| 4 | state | Paused | `#state-paused` |
| 5 | state | Result | `#state-result` |
| 6 | state | DataUnavailable | `#save-snackbar` and `window.__previewTest.setDataMode` |
| 7 | transition | begin/tutorial/skip/pause/resume/fail/retry | `[data-action]` handlers |
| 8 | transition | return confirmation | `#return-dialog` |
| 9 | component | Depth HUD | `#hud` |
| 10 | component | Input & Comfort | `#input-mode`, `#smooth-turn`, `#vignette` |
| 11 | component | Tutorial Coachmark | `#tutorial-coachmark` |
| 12 | component | Run Result | `#result-stats` |
| 13 | component | World warning language | `.shaft`, `.platform`, `.hazard` |
| 14 | binding | normal/fallback/error best score | `renderRecord()` + hidden test hook |
| 15 | binding | run depth/life/combo/item | `renderRun()` |

## 6 · Critique again

**Independent coverage rebuild** — 六个状态、全部进出路径、八类 SpatialUI 映射与两组数据绑定均可由公开事件或隐藏测试钩子触发；未发现仅写在文档而不可达的状态。

| Criterion | Met? | Evidence |
| --- | --- | --- |
| App's job is a clear decision/task outcome | yes | 选择落点并修正下降轨迹 |
| Form/scale follows spatial justification | yes | Stage 承载纵深与运动，面板只服务静止状态 |
| Spatialization justified affordance-by-affordance | yes | §1 |
| ≥3 alternatives compared | yes | §2 |
| Every surface records default/min/max | yes | §3 |
| Design derives from domain | yes | 纪录地层环与纵向落点结构 |
| SpatialUI bundle inline and tags wired | yes | bundle 内联；事件监听公开 CustomEvent |
| No unjustified native control duplicate | yes | 产品 UI 不含 native button/input/select/textarea |
| Root uses vibrant + Material.Regular glass | yes | 主题安装与 `.spatial-window` material var |
| No design/debug-only controls | yes | 测试状态仅通过脚本钩子触发 |
| Triggerable state machine, full coverage | yes | `setState`, action handlers, test hook |
| Signature present, surroundings quiet | yes | 纪录环为唯一强强调，HUD 低密度 |

**Patch log**

| Round | Problem | Target | Expected improvement | Re-ran Build+critique? |
| --- | --- | --- | --- | --- |
| 1 | 返回地表缺少不可逆动作确认 | `#return-dialog` | 防止误触中断本局 | yes |
| 2 | 错误数据状态不应占用产品入口 | `window.__previewTest` | 保持可测且不暴露调试 UI | yes |

**Device validation** — `not_performed`（Web 只验证逻辑与布局；真机舒适度、遮挡、物理尺度和性能仍待验证）。

**Verdict** — `pass`。设计门禁所需状态、组件、数据与空间策略完整，允许进入 PICO 运行时实现。
