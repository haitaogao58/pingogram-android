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
