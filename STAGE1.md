# 阶段 1：门面玻璃化（2026-12-21）

念海真机截图反馈逐条落实（stage0.2 演示模式验收后）：

1. **聊天文件夹条太扁、没玻璃感** → `FolderTabs` 改液态玻璃胶囊（薄 tint、全分辨率采样、
   高光边），芯片容器加高到 48dp；选中芯片不再是实色薰衣草，改为芯片后一层半透明
   `secondaryContainer`（alpha 0.32）液态玻璃指示器，折射身后列表；编辑文件夹按钮改玻璃圆钮。
2. **大标题 Chats 平时被藏/折叠、必须使劲下拉（overscroll）才出现，下拉有明显阻尼感** →
   根因是 `exitUntilCollapsedScrollBehavior` 只用列表到顶后剩下的下拉量展开标题，回到顶部时
   标题常半折叠，overscroll 又带阻尼。改为 `enterAlwaysScrollBehavior`：下拉先展开标题、
   1:1 跟手无额外阻尼，上滑正常折叠成小标题；另加静止在顶部时强制 `heightOffset = 0`，
   进入页面/切文件夹/回页签时大标题完整可见，不需要下拉。
3. **顶右按钮** → 删除 @（Mentions）按钮；铅笔（新聊天）从悬浮底栏旁合并到顶右一排：
   搜索、铅笔、头像，全部缩小为 40dp 液态玻璃小圆钮（头像 40dp 玻璃环）；去掉悬浮铅笔 FAB
   （宽屏 rail 的 New chat 保留）。条件按钮（草稿/未回复/下载/隐藏归档）仍只在有内容时出现。
4. **悬浮底栏四页签** → 对话 / 通讯录 / 代理 / 设置。新增 `ProxyRoute` + `ProxyScreen`
   玻璃占位页（写明 sing-box 后续开发、现在无功能），图标 `ic_public`（地球）。
5. **通讯录与设置玻璃化** → 通讯录顶钮、Invite/My QR/Scan、搜索框、同步卡片与 Turn on、
   Sync now/Invite 小按钮全部液态玻璃；设置账号卡改玻璃、Edit profile/QR code/切换账号
   玻璃按钮、搜索钮与搜索框玻璃化；设置页账号卡下方新增 8 个液态玻璃参数滑杆
   （折射高度/折射量/色散/高光强度/表面底色/顶部光泽/背景模糊/饱和度），实时生效、
   松手持久化（`GlassSettings.save`），带恢复默认。列表行本体不逐个折射防掉帧。
6. **底栏选中指示器无玻璃效果、零透明度** → 指示器改为真液态玻璃：半透明
   `secondaryContainer`（alpha 0.32）、折射身后内容、高光描边，宽度/透明度弹簧滑动保留；
   四页签大字体下标签测宽不 fit 时未选中只显图标、选中显文字，不挤压变形。
7. **下拉展开快捷键（念海新想法）** → 聊天列表顶部使劲下拉、大标题完全展开后继续下拉，
   展开区跟手打开两个液态玻璃按钮「下载列表 · Downloads」「收藏夹 · Bookmarks」
   （接现有 Downloads 页与 Bookmarks/Saved Messages 入口，均为真实功能）；拉过 55% 松手
   吸附保持可点，未拉够松手弹簧收起，上滑先收起展开区，静止不占版面。

backdrop：`PingogramApp` 现在把 `LocalGlassBackdrop` 同时提供给内容层，页内玻璃
（顶钮、文件夹条、卡片、滑杆）与悬浮底栏采样同一份记录内容，滚动时折射身后内容；
miuix 捕获会排除玻璃表面本身。玻璃参数仍守第一定律：薄表面、无默认模糊、
`downscaleFactor = 1f` 全分辨率采样。

验证与交付见下方构建记录。

## 构建记录（2026-12-21）

- 本地离线编译：`:feature:chats:compileDebugKotlin`、`:feature:contacts:compileDebugKotlin`、
  `:feature:settings:compileDebugKotlin` 均通过（settings 需排除已知 javac Worker Daemon
  TCP 拦截的 `:core:notifications:compileDebugJavaWithJavac`）；app 层语义编译由 CI 验证。
- 提交 `1d1586c0`（29 个文件）推 fork https://github.com/haitaogao58/pingogram-android 。
- CI run 50665157921：debug apk / quick checks / apk size 成功；check 分片仍红
  （已知玻璃层 ktlint/detekt 风格与截图金图问题，不影响 APK，阶段 2 前清理）。
- APK：`~/workspace/your_files/LiquidGlassTG-stage1-debug.apk`（arm64，88,844,539 字节，
  包名 dev.kyralabs.pingogram.debug，versionName 0.0.0-dev，minSdk 26，targetSdk 36，
  SHA256 a7381e83…0a67）。覆盖安装 stage0.2，演示模式入口不变。

## stage1.1 真机截图修复（2026-12-21）

念海 stage1 截图反馈逐条修：

1. **底栏只剩 Chats 胶囊、其余页签消失** → 根因：选中指示器 `Box(Modifier.fillMaxSize())`
   让第一个页签按整条底栏宽度测量，把通讯录/代理/设置挤出。改 `matchParentSize()`，
   四页签恢复可见可点。底栏玻璃参数按念海要求不动（彩虹折射他认可）。
2. **下拉阻尼感 + 标题形态** → 按念海修正：静止小标题 Chats，下滑变大标题的同时显示
   下载/收藏夹按钮，上滑收回。根因阻尼：Material enterAlways 靠列表 overscroll 剩余量
   展开标题。改 pinned 行为 + 最外层 NestedScrollConnection 在 onPreScroll 1:1 消费下拉，
   同步驱动标题 heightOffset 与展开区，绕开 overscroll。拉过 55% 吸附展开。
3. **下载/收藏夹按钮** → 纯图标 40dp 玻璃圆钮，与顶右搜索/铅笔同尺寸，无文字
   （无障碍名保留「下载列表」「收藏夹」），大标题下方左排。
4. **文件夹条裸文字 + 滚动叠字** → 玻璃高光原为纯白描边，浅色背景不可见：玻璃描边
   加 outlineVariant 细边（全 app 玻璃受益）；文件夹胶囊 tint alpha 0.06→0.5、
   选中指示器 0.32→0.5，滚动时行从其下过被压暗不再叠字。
5. **顶右裸图标、头像大一圈** → 搜索/铅笔玻璃钮 tint 加深至可见；头像被 48dp 最小
   触摸目标撑大，取消后与另两钮同为 40dp 圆形玻璃环。

本地 `:feature:chats:compileDebugKotlin` 离线通过；app 层由 CI 验证。
- 提交 `e2a63836` + `60484568`（底栏玻璃描边也还原原样）推 fork；CI run 50675080147：debug apk / quick checks 成功，
  check 分片仍为已知风格/金图红。APK `~/workspace/your_files/LiquidGlassTG-stage1.1-debug.apk`
  （arm64，88,844,375 字节，包名 dev.kyralabs.pingogram.debug，versionName 0.0.0-dev，
  minSdk 26，targetSdk 36，SHA256 763ed21c…a4ea，aapt 校验通过）。
