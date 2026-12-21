# Stage 4.2：玻璃标准统一到悬浮底栏

用户真机反馈：聊天对话组件带灰边、高光很假，显得廉价；文件夹标签被私自加了白边和一点灰边。要求：悬浮底栏源码是最完美的液态玻璃，把它的源码和接口克隆出来直接接入别的组件，不要参数模仿。

## 标准与接口

唯一标准是悬浮底栏 pill（`PingogramNavigationBar`）的玻璃：薄 tint（`GlassCanonical.surfaceTint`，surfaceContainerHigh × 0.05）、真折射采样身后内容、lens 边缘的白色高光 rim、零描边。

抽出的共享入口在 `core/ui/.../glass/LiquidGlass.kt`：

```kotlin
fun Modifier.canonicalGlass(
    shape: Shape = RoundedCornerShape(50),
    tint: Color = Color.Unspecified,   // 默认即底栏 surfaceTint
    pressProgress: () -> Float = { 0f },
    pressScaleX: Float = 1f,
    pressScaleY: Float = 1f,
    sampleBackdrop: Boolean = true,     // 性能分级：小面/重复面关采样
    refractionScale: Float = GlassCanonical.REFRACTION_SCALE,
)
```

它内部就是底栏原样的实现（原 `liquidGlass` 已降为私有实现，只被这个入口调用）。底栏 pill 和选中指示器本身也改走 `canonicalGlass`，保证同源一份材质代码，不存在「底栏一份、别处模仿一份」。

接入规则：调用方只传 `shape`；确需语义色时传 `tint` 颜色（选中态 selectedTint、primary、删除 error、气泡的 container 色），但 tint 的 alpha 配方、blur、折射、高光逻辑不许 per-component 改。形状不同只换 shape 参数（气泡圆角、卡片圆角、胶囊），材质一份。

`sampleBackdrop = false` 是性能分级（气泡、设置行、卡片等小面/重复面不逐个真采样），但走的是同一入口的同一表面配方：薄 tint + sheen + 底栏同款高光 rim，不靠描边冒充玻璃。

## 扫到并清除的非标准边/假高光

1. **默认灰边（影响面最大）**：`liquidGlass` 默认 `edgeAlpha = IN_PAGE_EDGE_ALPHA = 0.6`（4.1 恢复的），所有没显式传 0 的玻璃面都画一圈 outline 灰描边 + 底部黑 shade + 弱化版白 rim。已删除参数与整条描边路径，高光只剩底栏原样 rim（白渐变 1.0/0.35/0.75 × highlight 滑杆，1.5dp，描在 shape 精确轮廓上——底栏均匀胶囊几何不变，气泡非对称小角也不再 overshoot）。
2. **工具栏 edgeAlpha = 0.35**（4.1 新增 GlassToolbar）：归零删除，选中/媒体/下载工具栏与底栏同材质。
3. **消息气泡自绘**（ChatGlass.chatGlassBubble）：灰描边 outline × 0.22 + 手写假 sheen（白 0.16）+ 手写假 rim（0.65/0.18/0.45、1dp）。整段删除，气泡改接 `canonicalGlass(shape, tint = container × 0.86, sampleBackdrop = false)`。
4. **兜底路径假渐变**：不采样分支额外叠了一层白 0.14→黑 0.04 渐变，底栏没有，已删，兜底就是底栏表面配方本身。
5. **文件夹标签**：容器与选中 chip 本就用 canonical tint，但吃默认灰边（第 1 条），现随入口统一，白边只剩底栏同款高光、灰边消失；选中/未选中靠 tint 深浅区分。
6. **Surface 描边转发**：GlassMaterialSurface 把调用方 `border` 转发给 Material Surface 画灰边，现强制 `border = null`。
7. **分隔线假高光**：GlassMaterialHorizontalDivider 的 sheen 渐变 + 顶部白发丝线已删，只剩功能性线条本身。

全仓 94 处玻璃调用（52 个文件）已从 `liquidGlass` 接入 `canonicalGlass`：底栏/指示器、文件夹条与 chip、气泡、顶栏 pill、输入栏、日期 pill、卡片、设置行、按钮、芯片、工具栏、搜索框、弹窗、菜单、底部 sheet 等。

保留的轮廓（控件本体，不是玻璃边）：未选中单选/复选的圆环（无环则控件不存在）、头像/故事环、选中态 primary 环、表格线、输入框的聚焦/错误态边框语义。

## 验收点

- 聊天页气泡：无灰边，高光与底栏同一种 rim；和底栏并排看是同一材质。
- 文件夹标签：无私自白边、无灰边，选中 chip 与底栏选中指示器同材质。
- 卡片/设置行/按钮/工具栏/弹窗：无灰描边、无假高光渐变。
- 底栏本身观感与 4.1 一致（同源入口，未改参数）。
- 性能：气泡/行/卡片仍不真采样，滚动帧感不回退。

## Stage 4.2b：姐妹团审阅后的接口锁定修正

姐妹团三家审完底栏源码、4.2 的 `canonicalGlass` 接口与文件夹标签，一致结论：方向对、能调用，但接口没锁死——任意 `Color`/alpha、`refractionScale`、press 参数和 `sampleBackdrop` 布尔都能绕过底栏配方，且同名公私 `canonicalGlass` 重载已让 CI 编译失败。4.2b 做四件修正，硬约束不变：底栏 pill 本身字节级观感不变（Full 采样、原 tint 配方、原 rim 几何在底栏尺寸/圆角下结果一致）。

### ① 编译/正确性

- 同名公私重载合并：删转发层与私有 `liquidGlass`，只剩一个私有实现体 `glassBody`，公开入口 `canonicalGlass`（静态）与 `canonicalGlassInteractive`（带 press）共用它，无同名同签名冲突，fallback 与采样路径是同一份表面配方。
- `glassContentSource` 顺序翻转：原 `glassAuroraBackground().glassBackdropSource(backdrop)` 中 aurora 画在记录层外、采不到（Modifier 链由外向内，`layerBackdrop` 记录其后绘制的内容）；改为 `glassBackdropSource(backdrop).glassAuroraBackground()` 并注释，与 `GlassBackdropBackground` 内层既有顺序一致。`GlassShaderWarmup` 的同款手写顺序一并翻转。注：`PingogramApp` 内容盒的 aurora 仍在内容记录层外（底栏采样关系），为保底栏字节级不变本轮未动，待单独确认。
- 旧 in-page edge alpha 常量全仓 grep 为零（连历史注释里的名字一并去掉）。
- `folderButtonColors` 未选中 `containerColor` 与 `checkedContainerColor` 均为透明（已核，注释标明），`GlassMaterialToggleButton` 的 checked/unchecked 容器同样透明，无双层 tint 盖玻璃。
- 删 `FolderTabs` 未用的 `barColor` 参数与调用点（`FolderButtonGroup` 私有参数）。

### ② 接口收死

```kotlin
fun Modifier.canonicalGlass(
    shape: Shape = RoundedCornerShape(50),
    tint: GlassTint = GlassTint.Surface,
    sampling: GlassSampling = GlassSampling.Fallback,
    elevationHint: Float = 0f,
): Modifier

fun Modifier.canonicalGlassInteractive(
    shape: Shape = RoundedCornerShape(50),
    tint: GlassTint = GlassTint.Surface,
    sampling: GlassSampling = GlassSampling.Half,
    elevationHint: Float = 0f,
    pressProgress: () -> Float = { 0f },
    pressScaleX: Float = 1f,
    pressScaleY: Float = 1f,
): Modifier
```

- tint 改语义角色枚举 `GlassTint`（Surface/SurfaceHighest/Selected/SelectedStrong/PrimaryContainer/PrimaryContainerStrong/TertiaryContainer/Primary/PrimarySoft/Error/ErrorStrong/Menu/Sheet/Dialog/Inverse/Row/Card/TopBar/Panel/Transparent/BubbleOwn/BubbleOther/BubbleSelected/BubbleChannel/八个发送者色相 vivid+tinted），alpha 配方全部内部化，`canonicalGlass` 不再收 `Color`。近似 alpha 按色相归并到角色 alpha（如 secondaryContainer 的 0.25/0.28/0.35/0.38 → Selected 0.32，dialog 面的 0.85/0.88 → Dialog 0.82）。气泡角色从主题 `pingogramColors` 解析（own/other/selected/channel/色相），`BubbleStyle` 携带角色，发送者色相不丢。Material 镜像层（GlassMaterial/2/3）收到的 container 颜色按色相分类到角色（`glassTintRole`），未知色相走 fallback 角色，不带任意颜色/alpha 进玻璃。
- `refractionScale` 暴露删除，折射为内部常量 `GlassCanonical.REFRACTION_SCALE`。
- press 参数只进 `canonicalGlassInteractive`，静态入口不暴露。
- `sampleBackdrop` 布尔改三档 `GlassSampling(Full/Half/Fallback)`，默认 Fallback，真采样显式 opt-in；Half 为真降采样（`drawBackdrop` 路径 `downscaleFactor = 2`，每轴半分辨率，lens 已按该因子缩放参数）。94 处 `canonicalGlass` 调用逐处标注（直接调用 92 处：Fallback 77 / Full 5 / Half 6 / 包装透传 4；交互入口 2 处），包装层（GlassMaterial/2/3、GlassToolbar、ChatGlass、ChatsGlass、ComposerField、ReactionToggleButton、MoreReactionsButton 等）的 tint/sampling 参数同步收敛到枚举，调用方一并改。

分级清单：

- **Full**：悬浮底栏 pill 与选中指示器（`PingogramNavigationBar`）、`GlassBottomBar` pill 与指示器、着色器预热 chip。仅此五处。
- **Half**：文件夹外壳与选中 chip、顶栏（`topBarGlass`）、composer pill、FAB/ExtendedFAB、悬浮工具栏 pill（`glassToolbarPill`）、搜索框 capsule、聊天/搜索悬浮按钮与面板（GlassButton/GlassIconButton/GlassPanel/chatGlass/chatsGlass 等包装默认档）、选中 reaction chip。
- **Fallback**：列表行、卡片、气泡、设置行、普通 chip、复选/单选、滑杆、菜单组、底部 sheet、对话框、snackbar、tooltip、badge、日期选择——含模态面：sheet/dialog/menu 在独立窗口，采不到 activity 窗口的记录层，强制真采样只会采到错位/空背景，故模态面留在 Fallback（与「模态 Half」的字面分级有此一处例外，理由如上）；窗口内悬浮模态工具栏走 Half。

### ③ 几何适配进统一实现内部（底栏不触发）

- rim 宽 `min(1.5dp, 圆角半径 × 0.12)`（下限 0.5dp），半径从 shape outline 推导；底栏大圆角仍 1.5dp，小圆角面（复选框 7dp、tooltip 12dp）按比例变细。
- 长气泡/方卡/整行（圆角半径 < 短边 × 0.35 且长宽比 > 1.6）高光改边缘法线式垂直渐变（顶强 1.0、侧弱 0.35、底中 0.75），不再对角渐变；全胶囊/圆（底栏、文件夹、选中 chip、composer）保持对角原样。
- 边缘法线 rim 路径内缩半线宽，避免贴边行 rim 被 clip 切掉一半；对角 rim（底栏）几何原样居中描边。
- 浅色面底部方向性 shade：`elevationHint` 参数（默认关、底栏不传），文件夹外壳/选中 chip、顶栏、工具栏 pill 传 1f，底部黑渐变至 0.07。
- fallback 假渐变降弱：未采样面 sheen 系数 0.65 → 0.45（白约 0.085 → 0.06 量级），消除灰塑料感；采样面（底栏）sheen 不变。API < 33 时底栏走 fallback，sheen 随之变弱，是本轮唯一触及底栏的路径（仅旧系统）。

### ④ 文件夹标签

- 选中 pop 收敛：删未选中 0.92 的整容器缩放（连标签一起缩），只剩按压 0.97 的 squash，与其他玻璃按钮一致。
- 浅色轮廓靠 Half 折射 + rim + elevationHint 底部 shade，不加灰边；选中/未选中容器均透明（见 ①）。

### 验收点（4.2b 追加）

- 底栏与 4.2 并排无变化；文件夹标签无灰边、选中 chip 与底栏指示器同材质、按压才缩。
- 气泡/行/卡片高光为边缘法线式，rim 不被切；小圆角控件 rim 变细。
- 滚动帧感：行/卡片/气泡仍 Fallback，悬浮 chrome Half 降采样。
