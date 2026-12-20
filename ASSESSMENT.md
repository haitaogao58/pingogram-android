# 液态玻璃 Telegram（fork Pingogram）评估报告

日期：2026-12-20。底座：kyra-labs/pingogram-android（GPL-3.0），main 分支 tarball 获取
（403MB，git clone 太慢已弃用；体积大主因是截图测试金图，feature/*/src/test 合计约 460MB）。
源码位于 `~/workspace/liquid-glass-telegram/`。本阶段未改任何 UI 代码，未推送 GitHub，未写入任何真实密钥
（secrets.properties 为 example 占位值，git-ignored）。

## 1. 源码规模

- Kotlin 文件 4,742 个、约 67.9 万行（含 .kts）；其中 src/main 3,063 个文件、约 42.1 万行，
  测试约 1,596 个文件。对比：爱欲播放器全部 Kotlin 约 3,343 行——底座是播放器的 ~126 倍。
- 模块（settings.gradle.kts）：`:app`、`:benchmark`、core 10 个
  （common/data/datastore/demo/domain/navigation/notifications/tdlib/testing/ui）、
  feature 11 个（auth/calls/chat/chats/contacts/feedback/media/miniapp/profile/scanner/settings），
  外加 included build `build-logic`（convention 插件 + detekt-rules）。
- 分布：feature 2,733 文件/44.3 万行，core 1,673 文件/19.5 万行，app 245 文件/3.3 万行。
  最大模块 feature/chat（main 679 文件）、feature/settings（397）、feature/chats（181）。
- UI 层：没有独立 design-system 模块；设计系统 = `core/ui`（main 238 文件，其中 component/ 65 个共享组件、
  theme/ 31 个文件）+ 各 feature 自己的 ui 包。主题入口
  `core/ui/.../theme/Theme.kt` 的 `PingogramTheme`（MaterialExpressiveTheme + LocalPingogramColors +
  LocalPingogramSpacing），规范文档 `docs/DESIGN_SYSTEM.md`（Material 3 Expressive 全套）。
- 应用入口 `app/.../ui/PingogramApp.kt`，底栏 `app/.../ui/PingogramNavigationBar.kt`，
  新聊天按钮 `NewChatButton.kt`。applicationId `dev.kyralabs.pingogram`，debug 有 `.debug` 后缀；
  foss/gms 两个 flavor（foss 无 Google 服务，为默认）。

## 2. 构建可行性

### 版本对照（我们工具链 vs Pingogram）
| 项 | Pingogram | 我们（播放器） | 差距 |
|---|---|---|---|
| AGP | 9.5.3 | 9.5.3 | 一致 |
| Kotlin | 2.4.21 | 2.5.0 | 它旧一档；miuix-blur 0.9.5-rc06 是按新环境用的，接入时建议把 Kotlin 升到 2.5.0 对齐播放器，先验证编译再动 UI |
| Compose BOM | 2026.09.00 | 2026.12.00 | 它旧；material3 单独钉 1.5.0，与播放器一致 |
| compileSdk / target / min | 37 / 36 / 26 | 37.2 / 37 / 26 | 本机只有 android-37.2 平台，已用 curl 补装 android-37 平台（platform-37.0_r01.zip + 手写 package.xml） |
| Java/JVM target | 17 | 21（JDK 21） | JDK21 编 17 目标无问题 |
| Gradle | wrapper 9.9.4 | 本机 9.9.3 | 用本机 9.9.3 直接跑，不下 wrapper |
| media3 / activity | 1.11.1 / 1.13.0 | 相同 | 已在 local-maven |

### 依赖与离线构建
- local-maven 已有：AGP 9.5.3、material3 1.5.0、media3 1.11.1、activity 1.13.0 等播放器同款。
- 需新预取（local-maven 原本没有）：Kotlin 2.4.21 全家、Compose BOM 2026.09.00、Hilt 2.60.1 + KSP 2.3.14、
  Navigation 2.10.2、CameraX 1.7.0、Coil 3.6.3、WorkManager 2.12.0、DataStore 1.3.0、Glance 1.2.0、
  WebKit 1.18.0、Lottie 6.7.1、ZXing 3.5.4、LeakCanary 2.14（debug）、ktlint/roborazzi/baselineprofile/
  detekt 等构建插件。build_loop 的「离线编译→解析缺失坐标→curl 预取→重试」机制可直接复用，
  但插件是一个个冒出来的，首次要多轮迭代（见下「实际尝试」）。
- 项目 gradle.properties 设了 `org.gradle.jvmargs=-Xmx4g` + parallel + configuration-cache，
  按播放器心得（daemon fork 会被 TCP 拦截）必须用命令行覆盖：
  `-Dorg.gradle.jvmargs=<与 GRADLE_OPTS 一致>`、`-Dorg.gradle.parallel=false`、
  `-Dorg.gradle.workers.max=2`、`-Pkotlin.compiler.execution.strategy=in-process`、`--no-configuration-cache`。
  评估脚本在 /tmp/build_pingo.py（build_loop.py 的适配版，未改仓库文件）。
- TDLib / NTgCalls AAR：构建插件（build-logic PrebuiltAar.kt）会在配置期用 Java 网络从 GitHub Release 下载
  并校验 SHA-256，离线必然失败。已用 curl 预下载并放进插件期望的本地 Maven 布局，SHA 与
  libs.versions.toml 钉住的值完全一致，插件会判定 UpToDate 跳过下载：
  - TDLib 1.8.70（commit 23383aef21…）27MB → `core/tdlib/libs/maven/org/drinkless/tdlib/<commit>/`
  - NTgCalls（e8ab467185…-pingogram2）26MB → `feature/calls/libs/maven/io/github/pytgcalls/ntgcalls/<version>/`
  两处均为 git-ignored，fork 仓库不含 AAR，CI/他人构建时插件自动下载——开源分发无碍。
- secrets.properties：占位值（example 的 123456 / 32 位十六进制）可通过格式校验、先编译；
  真登录必须换念海自己的 api_id/api_hash。文件 git-ignored，仓库里只有 .example。

### 实际尝试（:app:assembleFossDebug，离线）
已实际尝试（占位 api_id，仅编译不登录），结论：**依赖与配置全部打通，卡在 AGP 的 javac Worker 进程**。

已解决：
1. 源码获取：git clone 13 分钟未完成，改 codeload tarball 403MB 约 3 分钟下完。
2. 平台缺失：补装 android-37 平台与 build-tools 36.0.0（curl 官方 zip + 手写 package.xml，
   revision 字段须与目录名一致，否则 AGP 报 corrupted）。
3. 插件/依赖离线预取：build_loop 机制共跑约 34 轮迭代（插件标记逐个冒出：embedded-kotlin、ktlint、
   android.library/lint/test、baselineprofile、google-services、hilt、play-publisher、kotlin compose/jvm/
   serialization、ksp、roborazzi、versions，随后各模块依赖成批冒出），local-maven 从 1.7GB 涨到约 2.7GB
   （8,300+ 文件）。中途给 build_loop 的缺失坐标正则补了 plugin artifact 格式（/tmp/build_pingo.py）。
4. TDLib/NTgCalls AAR 预下载后插件校验通过（写出 POM，判定 UpToDate），未走 Java 网络。
5. 配置阶段完整通过：23 个模块全部配置，资源处理、KSP（Hilt）、Kotlin 编译均已实际执行
   （core:tdlib、core:datastore 的 compileDebugKotlin 成功，生成 2,500+ class 文件）。

未解决（当前卡点）：
- `:core:datastore:compileDebugJavaWithJavac` 失败：AGP 9 的 javac 任务强制走 Gradle Worker Daemon
  （进程隔离），worker 回连 Gradle 的 TCP 被本机运行时拦截
  （`Peer did not prove it holds the expected connection token`）。
  已试无效：`options.isFork=false`（确认已生效）、`isIncremental=false`、
  `-Pandroid.useParallelAnnotationProcessing=false`、去掉代理环境变量。
  播放器没踩到是因为它没有 Java 源码、该任务 NO-SOURCE。
- 后续同类风险：D8/打包等若也走进程隔离 worker 会同样失败，需一并验证。

绕法（阶段 0 决策）：
a) 用 GitHub Actions 构建（fork 后仓库自带 CI，含 TDLib AAR 下载与 release 流程），
   本机只改代码、CI 出 APK 下载装机——与开源计划天然契合，念海提供 GitHub 登录后即可启用。
b) 继续在本机攻坚 worker 问题（查 AGP/Gradle 内部开关或给 worker 换通信方式），不确定性高。
c) 混合：日常小改用 CI，本地只做 Kotlin 编译检查（compileDebugKotlin 已证明可跑）快速验语法。
建议 a+c。注意 CI 构建需要把 api_id/api_hash 放 GitHub Secrets（仓库已有 OWNER_SETUP.md 说明），
不要写进仓库文件。

## 3. 玻璃化改造量

Material3 使用强度极高：material3 import 共 5,501 处、201 种符号；MaterialTheme 738 处。
主要组件调用点（grep 计数；括号内为文件数。已抽查 src/main 单独计数与全仓几乎相同，
如 Button 143、IconButton 134、TextButton 243、FilledTonalButton 61，测试不构成虚高）：

| 组件 | 调用点 | 组件 | 调用点 |
|---|---|---|---|
| Text | 2,066 (529) | Surface | 162 (140) |
| Icon | 557 (313) | Button | 145 (124) |
| IconButton | 134 (107) | ListItem | 68 (52) |
| TextField/OutlinedTextField | 62 (50) | Scaffold | 51 (50) |
| AlertDialog | 45 (38) | TopAppBar | 29 (28) |
| Badge | 19 | Chip（四类合计） | 33 |
| Checkbox/RadioButton | 23 | Slider | 6 |
| FAB | 3 | DropdownMenu | 4 |
| ModalBottomSheet | 2 | Switch | 1（多为自研 CheckSwitch） |

另有 TextButton/FilledTonalButton/OutlinedButton 约 325 处调用、213 个文件。
结论：**不存在一处替换的统一组件层**——core/ui/component 只有 65 个共享组件，
绝大多数页面直接用 Material3 组件。玻璃化不能靠换主题完成，必须：
(a) 先在 core/ui 新增液态玻璃组件层（移植播放器 LiquidGlass.kt + liquid/ 三件套，
GlassButton/GlassIconButton/GlassChip/GlassPanel/GlassBottomBar/GlassSlider + GlassSettings 参数），
(b) 再逐模块把按钮类组件替换过去。好消息：按钮类总量约 600+ 调用点、分布在 ~300 个文件，
是「逐文件机械替换 + 真机截图验收」的量级，不是重写。

关键文件：
- 聊天列表：feature/chats/ui/ChatListScreen.kt、ChatListTopBar.kt、ChatRow.kt、FolderBar.kt/FolderChips.kt；
  app 层 PingogramNavigationBar.kt、NewChatButton.kt。
- 聊天页：feature/chat/ui/ChatScreen.kt、MessageBubble.kt + Bubble*.kt 一族、composer/ComposerField.kt、
  ChatComposerParts.kt、ChatHeaderActions.kt。已有壁纸层 core/ui/wallpaper/ChatWallpaperLayer.kt 与
  WallpaperBlur.kt——玻璃采样背景的现成挂点。
- 设置页：feature/settings/ui/AppearanceScreen.kt 等（玻璃参数滑杆放这里，与外观设置同页最自然）。
- 主题：core/ui/theme/Theme.kt 是注入 GlassSettings 与 backdrop 的总入口。

backdrop 接入（沿用播放器双 backdrop 架构）：
- 内容层 backdrop：PingogramApp 根部用 glassBackdropSource 包住导航内容，悬浮底栏/顶栏/输入栏采样它
  （文字被掰弯才有液态感）；页面内按钮采样背景层（壁纸/装饰层）。
- 与播放器差异：这里有导航转场、list-detail 双栏、键盘顶起、弹窗层，backdrop 注入点要按
  「每个目的地一个 contentBackdrop」设计，不能全局一个。弹窗/菜单在独立窗口，采样不到下层——
  播放器没遇到过的问题，方案是弹窗内用半透明玻璃兜底（clip 后）或把弹窗改成页面内 overlay。
- 性能风险：聊天列表/消息列表里若每行都挂 drawBackdrop，滚动时大量离屏采样会掉帧。
  原则：玻璃只给悬浮层与按钮（顶栏、底栏、FAB、输入栏、菜单、弹窗、芯片、设置项按钮），
  列表行与消息气泡本体不做逐个折射（气泡可做极淡 tint + 高光边，不采样），
  这也符合第一定律（表面叠层吃折射）和「全局只要是按钮就玻璃」的原要求。
- 字体缩放：它自称 200% 字体可用，但换玻璃按钮后仍要按播放器教训逐页截图防挤压。

## 4. 分阶段计划

- 阶段 0（地基）：离线编译打通 → Kotlin 升 2.5.0/BOM 对齐验证 → 移植玻璃组件层到 core/ui
  （miuix-blur 依赖 + overrideLibrary 保 minSdk 26）→ 改名/改包名/签名（见下）。产出 v0.1 能装能登录的原样版。
- 阶段 1（门面）：底栏、顶栏、FAB、聊天列表页按钮/芯片、设置页外观区 + 玻璃参数滑杆（8 参数，持久化）。
  截图定参数口味。
- 阶段 2（聊天页）：输入栏、发送/附件/语音按钮、消息长按菜单、反应条、气泡高光边、壁纸采样。
- 阶段 3（其余页面）：设置全页、资料页、联系人、搜索、媒体查看器、通话界面、登录页。
- 阶段 4（长尾）：弹窗/底部表统一玻璃兜底、Mini App 容器边框、桌面小部件（Glance 无法折射，只能配色）、
  无障碍与大字体回归、上游合并策略。
节奏：每阶段一个可装 APK + 源码包，念海截图反馈后进下一阶段；与播放器 v1.x 的迭代方式一致。

改名/包名/签名：
- 名字不能叫 Telegram，也不宜继续叫 Pingogram（避免冒充上游）；新名待念海定。
  app_name 在 app/src/main/res/values/strings.xml，正文里还有多处 "Pingogram" 字样需批量替换。
- 包名建议 com.nianhai.<新名>，与官方 Telegram、原版 Pingogram 并存。改 applicationId 只动
  app/build.gradle.kts 一处（namespace 可保留 dev.kyralabs.pingogram 以减小改动，
  但开源观感上建议连 namespace 一起改，代价是全仓包名替换——评估后再定）。
- 签名：复用播放器固定 keystore 可行（同签名不同包名没问题），但 keystore 与密码绝不进开源仓库：
  .gitignore 已含 *.keystore、keystore.properties、secrets.properties；release 签名走
  keystore.properties 本地注入（它已有 ReleaseSigning 机制）。debug.keystore 是上游提交的共享调试签名，
  fork 后建议换成自己的固定签名，debug/release 同签以便覆盖升级。
- GPL 合规：保留 LICENSE（GPL-3.0）与 LICENSE-EXCEPTION.md、原作者署名与第三方声明
  （core/ui assets/licenses 有现成机制）；分发 APK 必须同时提供对应源码；改名后在 README 注明
  「基于 Pingogram 修改，非官方、与 Telegram 无关」。foss flavor 无 Google 服务，最适合开源分发；
  gms flavor 需自己的 Firebase 配置，初期可只发 foss（推送靠 UnifiedPush/保持连接）。

## 5. 还需要念海提供

1. api_id/api_hash：在 my.telegram.org 申请（应用名随意），走安全方式提供，不要发明文聊天。
   没有它只能编译、不能登录；占位值登录会被服务器拒绝。
2. GitHub 登录：等阶段 0 完成、要建 fork 仓库推送时再登录（安全卡片），现在不需要。
3. 新应用名字（决定包名与图标方向）；图标可沿用「液态玻璃 + 标志物」思路另做。
4. 真机截图反馈：每阶段装 APK 后截聊天列表/聊天页/设置页，定玻璃参数与挤压问题。


## 阶段0上 GitHub（2026-12-20/21）

Fork https://github.com/haitaogao58/pingogram-android ，阶段0提交 211f17bf 起，
CI 四轮分别卡 compileSdk 37.2、Kotlin 2.5 return-value checker、Hilt kotlin-metadata
2.4 上限（2.61 未解），暂未出 APK。详情与下一步修法见 STAGE0.md。
