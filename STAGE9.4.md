# Stage 9.4 液态玻璃预览 + 进度条玻璃化 + 滑杆乱跳根治

日期：2026-12-25。状态：本地实施完成，未推送、未编译（本地无 SDK），待 CI 与真机验收。

需求（特皮 2026-12-25 17:20 原话）：外观那边加一个液态玻璃预览，这样调节玻璃参数可视化比较好；所有可以滑动的进度条包括不可以滑动的进度条都要加上液态玻璃的效果，进度条上面的圆形拖动按钮也需要；拖动进度条的时候会乱跳，这个也要修。

## 预览位置

外观页「液态玻璃 · Liquid Glass」区顶部（标题行下方、折射高度滑杆上方）新增 `GlassPreviewCard`（GlassSettingsSection.kt）：168dp 高，底层是真实全局壁纸/极光（glassAuroraBackground），录制进自己的 backdrop，样本压在上面真折射：玻璃卡片（GlassPanel）+ 胶囊按钮（GlassButton）+ 选中/未选 chips（GlassChip）+ 可拖样本滑杆（GlassSlider，本地状态）+ 玻璃进度条（GlassProgressBar 带圆钮）。参数滑杆写 GlassSettings.params 实时生效，canonical glass 每帧读 params，折射高度/量、色散、高光、白边、表面底色、顶部光泽、背景模糊、消息模糊、饱和度、极光强度、壁纸模糊拖动时预览同步跟随，无需额外接线。

## 统一组件

新增 core/ui `glass/GlassProgress.kt`，全仓进度条统一走它，不逐个打补丁：

- `GlassProgressBar(progress, buffered, height, fillColor, showKnob)`：轨道 canonicalGlass 胶囊（薄 tint、真折射、零描边，底栏规格），已播段渐变发光填充，缓冲段低透明填充，圆钮玻璃 disc（9.3 disc 规则小圆盘无白圈）。
- `GlassProgressRing(progress, color, trackColor, strokeWidth)`：玻璃 disc + 进度弧，替代扁平环形指示器。

接入点：

- 可拖滑杆：GlassSlider 本就是玻璃轨+玻璃圆钮（本次修乱跳）；GlassMaterialSlider（全仓 SliderState 滑杆统一入口：视频 seek、资料页音频、慢速模式、自动下载、导出、外观步进、壁纸调暗等）轨道从扁平 Material track 换成 canonicalGlass 胶囊+渐变填充，圆钮原已是玻璃 disc；BufferedTrack（视频缓冲轨）改走 GlassProgressBar；黑胶播放器 seek 从原生 Material Slider 换 GlassSlider。
- 不可拖进度条：抖音媒体底部进度条改 GlassProgressBar（白填充、缓冲段、拖动时玻璃圆钮显形，seek 逻辑不变）；正在播放迷你条环、气泡下载环（DownloadRing，暂停时弧变淡）、下载列表暂停/继续环改 GlassProgressRing；补漏分段进度（CatchUpProgress）分段骑在 canonicalGlass 胶囊轨上。
- 全仓复查：原生 material3 Slider 只剩 GlassMaterialSlider 内部一处（Material 只管拖动/步进/无障碍机制，绘制全玻璃）；LinearProgressIndicator 全仓无残留。Glance 桌面小部件的 CircularProgressIndicator 是 RemoteViews 无法玻璃化，未动；评论抽屉/刷视频加载转圈是 indeterminate 加载指示、非进度条，未动。

## 乱跳根因与修复（GlassSlider，LiquidGlass.kt）

两个根因叠加：

1. 范围分母被钳到至少 1：fraction = value / max(span, 1)。顶部光泽（0..0.4）、置顶栏底色（0..0.85）等窄范围滑杆圆钮位置按 value/1 算，手指却按 x/width 映射真实范围，圆钮以错误比例追手指，看起来乱跳。改除真实 span。
2. 圆钮位置取外部 value：写玻璃参数会重组全 app 玻璃面，外部 value 比手指慢一帧以上，圆钮在手指位置与过期 value 之间来回snap。改拖动期间以本地 dragFraction 为准（onDragStart/onHorizontalDrag/tap 写入，松手/取消后清除），外部 value 仍实时更新供预览跟随，但拖动中不能移动圆钮；松手落盘（onValueChangeFinished）不变。

## 改动文件（11 个 .kt + 本文档）

- 新增 `core/ui/.../glass/GlassProgress.kt`
- `core/ui/.../glass/LiquidGlass.kt`（GlassSlider 乱跳修复）
- `core/ui/.../glass/GlassMaterial.kt`（GlassMaterialSlider 玻璃轨道）
- `core/ui/.../music/MusicVinylPlayer.kt`（seek 换 GlassSlider）
- `feature/settings/.../ui/home/GlassSettingsSection.kt`（预览卡）
- `feature/media/.../ui/BufferedTrack.kt`、`feature/media/.../ui/DouyinChrome.kt`（抖音进度条）
- `feature/chat/.../ui/nowplaying/NowPlayingBar.kt`、`feature/chat/.../ui/content/MediaControls.kt`（下载环）
- `feature/chats/.../ui/downloads/DownloadRows.kt`、`feature/chats/.../ui/catchup/CatchUpProgress.kt`

铁标准：canonicalGlass 底栏规格、零描边、不私加白边、底栏未动。

## 回退

逐文件回退到 Stage 9.3 即可：预览卡删 GlassPreviewCard 调用；GlassProgress.kt 删除并还原各接入点原绘制；GlassSlider 还原 fraction 与手势回调。无数据迁移，参数存储不变。

## 真机验收

- 外观页顶部预览：拖任意参数滑杆，预览卡片/胶囊/chips/滑杆/进度条实时变化；设全局壁纸时预览底是壁纸、无壁纸是极光。
- 滑杆拖动跟手不跳：重点顶部光泽、置顶栏底色（窄范围）与折射量、背景模糊（全 app 重组），圆钮贴手指、数值平滑、松手保存、重进外观页数值不回退。
- 媒体进度：抖音版底部玻璃轨、缓冲段、拖动玻璃圆钮、松手 seek；原版视频 seek 玻璃轨+缓冲。
- 音频进度：黑胶播放器 seek 玻璃滑杆拖动跟手；资料页音频滑杆玻璃轨。
- 下载进度：气泡下载环、下载列表环、正在播放环为玻璃 disc+弧，暂停状态可辨。
- 其他滑杆（慢速模式、自动下载、外观步进、壁纸调暗）玻璃轨+圆钮，步进吸附与无障碍不回归。
- 底栏观感不变、无白圈新增。

## 编译风险 / 未验证

- 未编译（本地无 SDK）。风险：SliderState.valueRange 公开性（material3 1.5，按公开 val 使用，GlassMaterialSlider/BufferedTrack 依赖）；GlassProgressBar 在抖音进度条中 progress lambda 每帧触发小范围重组（原 draw 阶段读，性能待真机看）；预览卡自带 backdrop 录制与页面 backdrop 并存的采样对齐；detekt/ktlint 格式。
- 自查：11 文件重复 import 无、括号平衡全过、无新增冗余判空、新增行 ≤120 列（LiquidGlass/GlassMaterial 超长均为既有行）；本次改动产生的未用 import 已清。
- 未验证：全部真机项如上；乱跳修复未经真机复现对比（录屏未逐帧核对，根因由代码审计得出）。
