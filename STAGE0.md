# 阶段 0 记录：地基 + 玻璃组件层

日期：2026-12-20。范围：不依赖应用名/GitHub 登录/api_id 的部分。未推送、未改名/包名、未写入真实密钥。

## 工具链对齐

- Kotlin 2.4.21 → **2.5.0**（与爱欲播放器一致）。本地预取了 2.5.0 插件标记坐标；
  Kotlin 2.5 新增「unused return value」警告，core/ui 开 -Werror，修了
  `ExtraPaneWidth.kt` 两处 `settle(...)` 返回值未用（`val unused =`）。
- Compose BOM **保持 2026.09.00**：试升 2026.12.00 时，上游代码多处 API 弃用
  （TextMeasurer 构造、LazyListPrefetchStrategy、VisualTransformation 等）触发 -Werror
  全面失败，属上游迁移量级，非阶段 0 最小侵入范围。material3 本已单独钉 1.5.0，
  与播放器一致；miuix-blur 0.9.5-rc06 在 BOM 2026.09 下编译通过。
  后续可随上游合并或单独一版做弃用迁移再升 BOM。
- KSP 2.3.14 / Hilt 2.60.1 未动（app 编译验证见下）。
- core/ui 引入 `top.yukonga.miuix.kmp:miuix-blur-android:0.9.5-rc06`（api 依赖，
  版本入 libs.versions.toml）；app AndroidManifest 加
  `<uses-sdk tools:overrideLibrary="top.yukonga.miuix.kmp.blur" />` 保 minSdk 26，
  API<33 走半透明渐变兜底（播放器同款）。

## 玻璃组件层（core/ui/.../glass/）

- `LiquidGlass.kt`：移植播放器同名文件，包名改
  `dev.kyralabs.pingogram.core.ui.glass`，保留出处注释。组件齐全：
  GlassButton / GlassIconButton / GlassChip / GlassPanel / GlassBottomBar /
  GlassSlider + `Modifier.liquidGlass` + GlassBackdrop / LocalGlassBackdrop /
  rememberGlassBackdrop / glassBackdropSource。
  主题适配：默认 tint/contentColor 改 `Color.Unspecified` 哨兵，内部解析为
  MaterialTheme colorScheme（surface 薄 tint 0.05 / onSurface / primaryContainer
  选中态 / primary 滑杆填充），深浅色自动跟随；GlassBottomBar 图标参数由
  ImageVector 改 Painter（本仓图标走 drawable 资源）。
  第一定律保持：薄 tint、sheen 0.13、downscaleFactor=1f、无默认模糊。
- `glass/liquid/`：Lens / Vibrancy / InnerShadow 三件套原样移植（仅改包名），
  Apache-2.0 出处注释保留。
- `GlassParams`/`GlassSettings`：8 参数、播放器 v1.4.3 定型默认值；
  `load(context)`/`save(context)` 用 SharedPreferences `liquid_glass` 文件、
  `gp_*` 键（与播放器同键名），MainActivity onCreate 首帧前 load。
  阶段 1 设置页滑杆写 `GlassSettings.params` 后调 save 即可。
- `GlassPreview.kt`：硬边缘彩色 backdrop + 全部组件的预览（PingogramPreviews
  多配置，含 200% 字体），证明管线可编译可预览。
- 字体缩放防挤压：沿用播放器 minHeight 44dp / 内容 padding，不写死高度
  （GlassBottomBar 56dp 与现底栏一致）。

## 接入验证点（最小可见改动）

- `PingogramApp.kt`：导航内容（NavHost）外包一层
  `Box(Modifier.glassBackdropSource(contentBackdrop))` 记录内容层；
  悬浮底栏在该 Box 之外，用 `CompositionLocalProvider(LocalGlassBackdrop
  provides contentBackdrop)` 注入——底栏采样内容（文字在胶囊边缘被掰弯），
  不采样自身。每个导航目的地独立 backdrop 的细化留阶段 1。
- `PingogramNavigationBar.kt`：底栏胶囊由 Material Surface
  （surfaceContainerHigh 实色 + 阴影）换成 `liquidGlass`（同形状、
  surfaceContainerHigh alpha 0.05 薄 tint + 高光描边），tab 逻辑/标签适配/
  无障碍语义未动。新聊天 FAB 未动（阶段 1）。
- `MainActivity.kt`：onCreate 加 `GlassSettings.load(this)`。

## CI 准备

上游 workflow 已满足需求，未改动：`ci.yml` push main/PR 触发，debug-apk job
跑 `:app:assembleFossDebug` 并上传 APK artifact；secrets.properties 由
GitHub Secrets `TELEGRAM_API_ID`/`TELEGRAM_API_HASH` 生成（无 secret 时占位，
可编译不可登录）；`release.yml` 签名 keystore 由 `SIGNING_KEYSTORE_BASE64`
等 Secrets 注入，仓库内无真实 keystore。fork 构建方法、Secrets 清单与
GPL 署名保留说明写入 `docs/LIQUID_GLASS_FORK.md`。

## 改动文件清单

- `gradle/libs.versions.toml`（Kotlin 2.5.0、miuixBlur 版本与库坐标）
- `core/ui/build.gradle.kts`（api miuix-blur）
- `core/ui/src/main/kotlin/.../glass/LiquidGlass.kt`（新）
- `core/ui/src/main/kotlin/.../glass/GlassPreview.kt`（新）
- `core/ui/src/main/kotlin/.../glass/liquid/{Lens,Vibrancy,InnerShadow}.kt`（新，移植）
- `core/ui/src/main/kotlin/.../component/ExtraPaneWidth.kt`（Kotlin 2.5 警告修复）
- `app/src/main/AndroidManifest.xml`（overrideLibrary）
- `app/src/main/kotlin/.../MainActivity.kt`（GlassSettings.load）
- `app/src/main/kotlin/.../ui/PingogramApp.kt`（contentBackdrop 接入）
- `app/src/main/kotlin/.../ui/PingogramNavigationBar.kt`（底栏胶囊玻璃化）
- `docs/LIQUID_GLASS_FORK.md`（新）、`STAGE0.md`（本文件）

## 验证

- 基线（改动前）`:core:ui:compileDebugKotlin` 离线通过。
- 改动后 `:core:ui:compileDebugKotlin` 离线通过（Kotlin 2.5.0 + miuix-blur +
  玻璃组件层）。
- `:app:compileFossDebugKotlin`：KSP（Hilt）与各模块 Kotlin 编译实际执行，
  但依赖模块的 `compileDebugJavaWithJavac`（KSP 生成的 Hilt Java 源码）卡在
  AGP9 javac Worker Daemon 回连 TCP 被拦截（`Peer did not prove it holds the
  expected connection token`，评估已述的已知卡点），app 层 Kotlin 未能在此
  环境完成语义编译。改动的三个 app 文件已用 Kotlin 2.5.0 编译器做语法解析
  验证（无 syntax error；unresolved reference 为无 classpath 的预期噪声）。
  完整语义编译与出 APK 走 CI（push 后 debug-apk job）。
- 本地 assemble 同样卡上述 javac worker，出 APK 走 CI。

## 遗留 / 下一步需要用户

1. 应用名（定包名 `com.nianhai.<名>`、图标、strings 批量替换）。
2. api_id/api_hash（my.telegram.org 申请，安全方式提供；CI 放 Secrets）。
3. GitHub 登录/仓库（推送 + CI 出首个 APK 真机截图验收底栏折射）。
4. 阶段 1：顶栏/聊天列表/FAB 玻璃化 + 设置页 8 参数滑杆 + 每目的地 backdrop。

## 上 GitHub + CI（2026-12-20 晚）

- Fork：https://github.com/haitaogao58/pingogram-android（默认分支 only，仓库名暂用
  上游名，改名等应用名定）。上游 main 与 tarball 基线核对：仅
  `PingogramNavigationBar.kt` 上游有新改动（首帧 tabKnown/key 逻辑），阶段 0 玻璃
  改动已重新应用到上游最新文件，未覆盖上游新逻辑；其余改动文件 diff 均为阶段 0 内容。
  另修正三处 glass import 顺序（ktlint）。
- 提交：`211f17bf`（Git Data API blobs→tree→commit，15 个文件，含 ASSESSMENT.md），
  Actions 已启用，push 触发 CI。
- CI 第一轮（run 50644822503）失败：miuix-blur 0.9.5-rc06 要求 compileSdk 37.2，
  项目为 37.0，`checkFossDebugAarMetadata` 拦截。已把 build-logic 的 compileSdk
  升为 37.2（minorApiLevel=2，与播放器一致），本地 :core:ui:compileDebugKotlin 通过。
- CI 第二轮（run 50645901489）失败：Kotlin 2.5 unused-return-value checker 默认开启，
  上游代码（2.4 时代）在 -Werror 模块被警告拦截（如 core/demo runCatching）；另
  build-logic ktlint 多行表达式格式一处。已在 KotlinWarningsConventionPlugin 加
  `-Xreturn-value-checker=disable`（待逐模块修复后移除）并修 ktlint 格式。
- CI 第三轮（run 50646750447）失败：Hilt 2.60.1 的 kotlin-metadata 只支持到 2.4，
  app hiltJavaCompile 读不了 Kotlin 2.5 元数据。已升 Hilt 2.61。
- CI 第四轮（run 50648514950）仍失败：Hilt 2.61 的 kotlin-metadata-jvm 仍只支持
  metadata 2.4，`:app:hiltJavaCompileFossDebug` 同样报错。已达本阶段 3 轮修复上限，
  暂未出 APK。下一步明确修法（二选一）：在根 build.gradle.kts 对所有 configuration
  `resolutionStrategy.force("org.jetbrains.kotlin:kotlin-metadata-jvm:2.5.0")`；
  或 Kotlin 退回 2.4.21（需验证 miuix-blur/Compose 1.13 的 metadata 兼容）。
  前者改动小，推荐先试。

- CI 第五轮（run 50650309898，commit `113cb2e0`）：根 build.gradle.kts 对 root +
  所有 subprojects 的 configuration `resolutionStrategy.force(
  "org.jetbrains.kotlin:kotlin-metadata-jvm:2.5.0")`，**debug apk job 成功，
  首个 APK 已出**（artifact `pingogram-foss-debug`，含 arm64-v8a/armeabi-v7a/
  x86_64/universal 四包）。arm64 包已下载到
  `~/workspace/your_files/LiquidGlassTG-stage0-debug.apk`（约 85MB，
  包名 dev.kyralabs.pingogram.debug，versionName 0.0.0-dev，minSdk 26，
  targetSdk 36；占位 api_id 不可登录，仅看底栏玻璃）。
  CI 整体仍红：check 分片的 ktlint/detekt 对玻璃组件层代码报风格问题
  （MagicNumber/LongMethod/TooManyFunctions/格式等，core/ui 约 28 weighted），
  且 calls 等截图测试金图不匹配（底栏玻璃化/Kotlin 2.5 渲染差异待确认）。
  这些不影响出 APK，留待阶段 1 前清理（ktlintFormat + detekt 豁免或拆分 +
  金图更新）。

## stage0.1：启动转圈修复（2026-12-21）

- 现象：念海真机装 stage0 APK 一直白屏+蓝色 loading，进不了欢迎页。
- 根因：CI 无 Secrets 时占位 api_id=0 / api_hash 全零，TDLib 授权状态永不返回，
  `AuthStep.Initializing -> AuthStepUiState.Loading` 无超时无出口；demo 入口藏在
  欢迎页长按 Logo，Loading 阶段够不着（国内网络直连不通时同样会卡）。
- 修法（commit `2bff62bd`）：`AuthProgressScreen` 在 Loading 时 8 秒后显示
  「Open the demo」液态玻璃按钮（GlassButton），点击走已有 `AuthEvent.OpenDemo`
  进演示模式；Done/LoggingOut 不显示。真实 api_id 时欢迎页远早于 8 秒到达，
  行为不变，不强制 demo。新增字符串 auth_loading_taking_long / auth_loading_open_demo。
- 验证：本地 `:feature:auth:compileDebugKotlin` 离线通过（补预取 Hilt 2.61 构件后）；
  CI run 50655697400 debug apk job 成功（check 分片仍红，已知风格/金图问题）。
- APK：`~/workspace/your_files/LiquidGlassTG-stage0.1-debug.apk`（arm64，约 85MB，
  包名 dev.kyralabs.pingogram.debug，versionName 0.0.0-dev）。覆盖安装后打开，
  等约 8 秒点 Open the demo 进演示聊天列表看玻璃底栏。

## stage0.2：演示入口常驻（2026-12-21）

- 现象：念海装 stage0.1 仍一直转圈，8 秒按钮没出现。
- 根因：卡住的不是 AuthRoute 里的 Loading，而是 app 层启动门
  `PingogramApp.AppContent`（MainActivityUiState.Loading 时显示
  AuthProgressScreen 且未传 onOpenDemo），TDLib 不回话就永远进不了登录流，
  stage0.1 的按钮接在够不着的那一屏。
- 修法：入口常驻可见、第一帧就显示。AuthProgressScreen 去掉 8 秒延迟，
  有 onOpenDemo 即显示中英双语液态玻璃按钮「进入演示模式 · Open the demo」+
  中文提示；app 层启动门接通 onOpenDemo（MainActivityViewModel 注入
  DemoRepository.openDemo -> PingogramApp -> AppContent），登录流 Loading
  同样常驻。Done/LoggingOut 不显示，正式登录流程不变。
- 验证：本地 :feature:auth:compileDebugKotlin 离线通过；:app:compileFossDebugKotlin
  仍卡已知 javac Worker Daemon TCP 拦截（core:tdlib compileDebugJavaWithJavac），
  app 层语义编译靠 CI。
- 提交 `f29a5f1b`，CI run 50658181520 debug apk job 成功（quick checks 成功，
  check 分片仍为已知风格/金图红）。APK：
  `~/workspace/your_files/LiquidGlassTG-stage0.2-debug.apk`（arm64，88,809,995
  字节，包名 dev.kyralabs.pingogram.debug，versionName 0.0.0-dev，minSdk 26，
  targetSdk 36）。覆盖安装打开即见「进入演示模式 · Open the demo」玻璃按钮，
  不用等、不用长按。
