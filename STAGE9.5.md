# Stage 9.5 整体界面乱跳根治（进度条统一拖动态与布局固定）

日期：2026-12-25。状态：本地实施完成，未推送、未编译（本地无 SDK），待 CI 与真机验收。

需求（特皮 2026-12-25 17:23 原话）：其实是界面乱跳的比较多，就是整体界面，另外视频，音乐方面也检查一遍；都有进度条——视频、音乐、外观参数都有进度条，乱跳重点查所有进度条拖动与播放进度更新导致的界面跳动，统一进度条组件拖动态与布局固定。

## 乱跳根因清单（共性三类，统一修，不逐页打补丁）

1. **进度在组合阶段读、按比例布局**：GlassProgressBar 在 composition 读 progress、填充 `fillMaxWidth(fraction)`、圆钮 `offset` 布局；GlassSlider 用 BoxWithConstraints 子组合 + 填充宽度/圆钮 offset 按 fraction 布局，拖动轨道高度还动画 12→18dp 推邻居；GlassMaterialSlider（SliderState 版）轨道同款。播放每 tick、拖动每帧都重组+重布局整条进度条并波及周围界面。
2. **尺寸随状态变**：视频进度条圆钮显形时 GlassProgressBar 容器高 6→20dp（拖动开始整块 chrome 跳）；抖音底部进度区视频/相册/无三态高度不一（翻页跳）；倍速锁定圆圈 118→128dp 布局尺寸（手指进圈整层跳）；黑胶暂停角度归零（唱片跳）；歌名区有无作者高度不一、模式按钮标签长短宽度不一、时钟位数变化（切歌/播放跳）；列表抽屉高度随页签/空列表变；迷你条副标题有无高度不一；外观数值位数变化挤标签。
3. **状态回写竞态与整页重组**：外观页父级读 GlassSettings.params，拖一根滑杆整段（全部滑杆+预览卡+backdrop）每帧重组；GlassSlider 松手立即清 dragFraction，圆钮 snap 回过期外部值一两帧；评论抽屉无入场动画，整块下半屏一帧瞬现。

## 改动

统一进度条组件（所有进度条受益：外观参数、视频、音乐、下载、缓冲）：

- `GlassProgressBar`（GlassProgress.kt）：容器高度固定（≥20dp，圆钮显隐不改高）；填充/缓冲在绘制阶段画（drawWithContent 读 progress），圆钮图层阶段平移+透明度显隐。进度 tick 只重绘本条，零布局。
- `GlassSlider`（LiquidGlass.kt）：去掉 BoxWithConstraints；固定 40dp 高/12dp 轨/30dp 圆钮；拖动轨道膨胀改图层 scaleY；填充绘制阶段、圆钮图层阶段；松手后保留 dragFraction 直到外部值跟上（差 <0.01）或 350ms 超时，不再 snap 回过期值。9.4 的窄范围分母与本地拖动态保留。
- `GlassMaterialSlider` SliderState 版轨道（GlassMaterial.kt）：填充改绘制阶段读 st.value。

外观：

- `GlassSettingsSection`：父级不再读 params，每行 GlassParamSlider 以 select 自己读，拖一根只重组该行（玻璃面本身在绘制阶段读 params，只重绘）；标签行固定 24dp、数值固定 56dp 右对齐，位数变化不挤标签。预览卡本就固定 168dp，未动。

视频：

- `DouyinChrome` 底部进度区固定 40dp，视频进度条/相册分段/无三态同高，翻页不跳。
- `DouyinImmersive` 倍速圆圈固定 128dp，手指进圈改图层缩放（118/128），不再布局跳。
- `MediaCommentsDrawer` 入场改图层平移滑入（280ms），不再整块瞬现；下拉关闭手势不变。

音乐：

- `MusicVinylPlayer`：黑胶角度只在播放时累积、暂停停在当前角度（图层阶段读）；歌名/作者两行恒占高；模式按钮固定 88dp 宽；时钟固定 56dp；列表抽屉固定 520dp 高、列表 weight 填充，页签/空列表不改高。SeekBar 仍走统一 GlassSlider。
- `NowPlayingBar` 副标题行恒占高，迷你条高度不随曲目变。迷你条出现/消失的 expand/shrink 是既有空间动画，未动。

铁标准：canonicalGlass 底栏规格、零描边、不私加白边、底栏未动。

## 改动文件（9 个 .kt + 本文档）

- `core/ui/.../glass/GlassProgress.kt`、`LiquidGlass.kt`（GlassSlider）、`GlassMaterial.kt`（SliderState 轨道）
- `feature/settings/.../ui/home/GlassSettingsSection.kt`
- `feature/media/.../ui/DouyinChrome.kt`、`DouyinImmersive.kt`、`MediaCommentsDrawer.kt`
- `core/ui/.../music/MusicVinylPlayer.kt`
- `feature/chat/.../ui/nowplaying/NowPlayingBar.kt`

## 回退

逐文件回退到 Stage 9.4 即可，无数据迁移、参数存储不变。GlassProgressBar 容器固定 ≥20dp 是唯一可见尺寸变化（BufferedTrack 轨道容器 12→20dp，在 Material Slider 轨道槽内居中）。

## 真机验收

- 外观拖参数：整页不跳，预览实时跟随，数值位数变化标签不动，滑杆圆钮贴手指、松手不回跳。
- 视频拖进度：圆钮显形时底部 chrome 不跳，松手 seek 准；翻页（视频/图片/相册）底部不跳；倍速手指进圈圆圈平滑放大不跳，锁定胶囊出现不推内容；评论抽屉滑入、返回回图片。
- 音乐拖进度：seek 跟手、时钟不挤；暂停黑胶停在当前角度不归零；切歌（有无作者、模式切换）控制行不跳；列表抽屉切页签高度不变；迷你条切歌高度不变。
- 播放中（不拖）：视频/音乐/下载进度推进时周围界面静止。
- 底栏观感不变、无白圈新增。

## 编译风险 / 未验证

- 未编译（本地无 SDK）。风险：GlassSlider 的 LaunchedEffect(dragFraction, externalFraction, dragging) 超时清 dragFraction 与快速连拖的时序；drawWithContent 中 canonicalGlass 与填充的绘制顺序（与 9.4 子 Box 填充同为玻璃之上）；GlassProgressBar 圆钮 alpha=0 时仍组合一个玻璃 disc（采样成本小，真机看性能）；BufferedTrack 容器变高在 Material Slider 内的居中观感；黑胶 Animatable 无限累积后 snapTo 取模的连续性；评论抽屉 enterOffset 与下拉 dragOffset 叠加；detekt/ktlint 格式。
- 自查：9 文件重复 import 无、括号平衡全过、无新增冗余判空、新增行 ≤120 列（超长均为既有行）；本次改动产生的未用 import 已清（animateDpAsState、infinite transition 三件、heightIn）。
- 未验证：全部真机项如上；乱跳根因由代码审计得出，未逐帧核对录屏。
