# Stage 6.1 — 媒体查看页液态玻璃 + 顶栏裁剪修复

用户截图：媒体页顶栏/底栏工具胶囊扁平深灰；顶栏边框线被剪断、计数胶囊溢出。

## 方案（真采样，非快照）
- `MediaViewerScreen`：页面层（HorizontalPager 所在 `ViewerContent`）登记为 backdrop 记录层
  （`glassBackdropSource(mediaBackdrop)` 只包页面，不含 chrome）；顶栏、底栏、中央控制、
  缩放指示器在 Scaffold 槽位/覆盖层经 `LocalGlassBackdrop` 采样——与聊天页同一位置关系。
  翻页时记录层随 pager 移动，采样跟随。
- 底栏工具胶囊 `ViewerToolbar`：`glassToolbarPill` Fallback → Half，真折射照片。
- 计数胶囊 `PositionChip`：扁平 `background(onOverlay 16%)` → canonicalGlass CircleShape/TopBar/Half，
  字号 labelLarge→labelMedium、右边距收小，长计数（第 207514 个，共 207533 个）单行完整显示。
- 缩放指示器（倍率胶囊+提示行）、串流状态（Cookie 形进度底+状态胶囊）：扁平 mediaOverlay →
  canonicalGlass TopBar/Half。
- 视频：PlayerSurface 非 Compose 绘制、进不了记录层；其下缩略图/迷你缩略图层在记录内，
  视频 chrome 折射该层（同色系，玻璃模糊后观感一致）。照片为真折射当前帧。
- 保留扁平：LiveBadge（在页面记录层内，采样自身会反馈，属徽标类）、More 菜单（独立窗口，
  5.5 快照玻璃）、顶/底渐变 scrim（可读性衬底，非容器）。

## 顶栏裁剪修复（线都被剪断）
- 根因：顶栏是全宽 strip 玻璃（仅下两角 20dp），rim/高光线贴窗口边缘被 bounds 剪断；
  计数胶囊贴右缘、标题被挤成省略号。
- 修：顶栏改悬浮玻璃胶囊——状态栏 insets 外层 + 水平 12dp/垂直 8dp 内缩，
  `clip(RoundedCornerShape(28dp))` 与 canonicalGlass 同形，边框完整不切；
  包装层 strip 玻璃经新增 `glassEnabled=false` 关闭，单层玻璃；
  内层 TopAppBar insets 归零（insets 由外层承担），标题省略号保留、计数胶囊完整在胶囊内。

## 改动文件
- feature/media: MediaViewerScreen.kt、MediaToolbar.kt、MediaChrome.kt、PositionChip.kt、
  zoom/ZoomIndicator.kt、StreamingStatus.kt
- core/ui: GlassMaterial2.kt（GlassMaterialTopAppBar 新增 glassEnabled 参数，默认 true）

## 风险/验收
- 本地无 Java 靠 CI；括号平衡已核。
- 验收：照片页顶栏胶囊/计数/关闭钮、底栏工具胶囊边缘折射照片图案；翻页采样跟随；
  顶栏四边边框完整无剪断、计数完整、频道名省略号正常；视频页 chrome 有玻璃感；
  下拉关闭时 chrome 淡出无采样错位残影。
