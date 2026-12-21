# 液态玻璃全局审计（GLASS_AUDIT）

> 快照时间：2026-12-21 07:05（Asia/Shanghai）前后。审计期间仓库正被并行改动（`feature/chat`、`feature/chats` 的玻璃接入在分钟级增长），下文数字为该快照的真实 grep 结果，复跑会漂移；结论（哪类未玻璃、接入方式、独立窗口方案）不受个位数漂移影响。
> 本文件只做审计，不改源码。

## 0. 口径（数字怎么来的）

- 范围：`app/src/main`、`core/ui/src/main`、`feature/*/src/main` 下全部 `.kt`，共 **2088 个文件**（app 105 / core/ui 243 / auth 28 / calls 79 / chat 680 / chats 182 / contacts 35 / feedback 6 / media 135 / miniapp 46 / profile 139 / scanner 12 / settings 398）。其余 `core/*`（common/data/datastore/demo/domain/navigation/notifications/tdlib/testing）无 `androidx.compose.material3` 引用，无 UI 面，不计。
- 方法：单次 `rg -o --with-filename -g '*.kt' '\b(<组件名>|…)\s*\(' app/src/main core/ui/src/main feature/*/src/main`，按出现次数计数（不是行数），再按模块/类别聚合。`import` 行无括号不计；注释里带括号的提及极少，可能有个位数虚高。
- 含预览：`src/main` 内的 `@Preview` 调用也计入（如 `GlassPreview.kt` 6 处），故「调用点」≈ 生产调用 + 少量预览，文中对玻璃类做了扣减说明。
- 含定义：自研封装的 `fun Xxx(` 也被计 1 次，下文逐类注明（如 `ConfirmationDialog` 40 含定义 1，`PingogramBottomSheet` 71 含定义 2 + 内部转发 1，外部调用 68）。
- 路径缩写：下文 `app/…` = `app/src/main/kotlin/dev/kyralabs/pingogram/…`，`core/ui/…` = `core/ui/src/main/kotlin/dev/kyralabs/pingogram/core/ui/…`，`feature/<x>/…` = `feature/<x>/src/main/kotlin/dev/kyralabs/pingogram/feature/<x>/…`（chat/chats/settings/contacts 多一层 `ui/`，按实际写）。

## 1. 玻璃基础设施现状（已有什么）

| 部件 | 定义点 | 说明 |
|---|---|---|
| `Modifier.liquidGlass(...)` | `core/ui/glass/LiquidGlass.kt:386` | 唯一玻璃表面实现：miuix-blur `drawBackdrop` + vibrancy + AGSL lens 折射/色散；参数 `tint / pressProgress / pressScaleX/Y / sampleBackdrop / refractionScale / edgeAlpha`。`sampleBackdrop=false` 或 API<33 或无 backdrop 时走半透明渐变兜底（同文件 else 分支） |
| `GlassCanonical` | 同文件 `:224` | 底栏 canonical 参数的单一出处，见 §2 |
| `GlassButton / GlassIconButton / GlassChip / GlassPanel / GlassBottomBar / GlassSlider` | 同文件 `:496/:557/:616/:654/:675/:747` | 现成玻璃组件。注意 `GlassBottomBar` 只有预览在用（生产底栏是 app 自研 `PingogramNavigationBar`），`GlassChip` 生产调用 0（仅预览 2 + 定义 1） |
| `LocalGlassBackdrop` + `rememberGlassBackdrop()` + `glassBackdropSource()` | 同文件 `:105/:242/:248`；提供点 `app/ui/PingogramApp.kt:256-266,306` | 全应用只有一个 backdrop：导航内容区 `glassBackdropSource` 记录，内容区与悬浮底栏都 `provides` 同一个。**没有**为对话框/面板/菜单准备的第二 backdrop |
| `Modifier.chatGlass` / `ChatGlassIconButton` / `chatGlassBubble` | `feature/chat/ui/ChatGlass.kt` | 聊天页封装：tint=`secondaryContainer@0.5`；气泡是半透明+描边+高光的 drawWithCache 假玻璃（不逐气泡折射，防掉帧），`BUBBLE_ALPHA=0.86` |
| `Modifier.chatsGlass` / `ChatsGlassIconButton` | `feature/chats/ui/ChatsGlass.kt` | 搜索/新建页封装：tint=`secondaryContainer@0.45`，`refractionScale=0.85` |
| `GlassSettings/GlassParams/GlassSprings` | `LiquidGlass.kt:122-162` | 折射/色散/高光/tint/sheen/blur/饱和/Q 弹参数，设置页滑杆调（`feature/settings/ui/home/GlassSettingsSection.kt`） |

玻璃调用总量（原始 grep）：`Glass*` 组件 79 + `liquidGlass/chatGlass/chatsGlass` modifier 60 = **139 处 / 60 个文件**。扣掉定义与实现内部调用（`LiquidGlass.kt` 15、`GlassPreview.kt` 6、`ChatGlass.kt` 4、`ChatsGlass.kt` 4）后，生产表面约 **110 处**。分布极不均匀：chat 66、chats 26、contacts 12、settings 9、app 4、auth 1；**calls/media/miniapp/profile/scanner/feedback 为 0**。

## 2. 底栏 canonical 参数（基准，勿改）

出处：`core/ui/glass/LiquidGlass.kt` 的 `GlassCanonical`（:224 起）+ 调用点 `app/ui/PingogramNavigationBar.kt:201-205`（胶囊）、`:264`（选中色）、`:348`（选中指示器）。

| 参数 | 值 |
|---|---|
| 胶囊 tint | `GlassCanonical.surfaceTint()` = `surfaceContainerHigh` @ alpha **0.05**（`SURFACE_TINT_ALPHA`） |
| 选中指示器 tint | `GlassCanonical.selectedTint()` = `secondaryContainer` @ alpha **0.32**（`SELECTED_TINT_ALPHA`），内容色 `onSecondaryContainer`，形状 `CircleShape` |
| 主操作 tint（同配方延伸） | `GlassCanonical.primaryTint()` = `primary` @ alpha **0.5**（`PRIMARY_TINT_ALPHA`，白字） |
| edgeAlpha | 底栏胶囊与选中指示器都传 **`edgeAlpha = 0f`**：只留白色高光边，不加 outline 描边、不加 guaranteed surface 兜底绘制，保持已验收原样。页内玻璃默认 `edgeAlpha = IN_PAGE_EDGE_ALPHA = 0.30`（stage2.1 由 0.85 减薄：0.85+灰兜底读作塑料） |
| refractionScale | `GlassCanonical.REFRACTION_SCALE = 1f`（底栏与页内一致；chats 封装 0.85、folder bar 等个别处另有注明） |
| 折射/色散/高光 | 来自 `GlassSettings.params`（默认 refractionHeight 24 / refractionAmount 28 / chromaticAberration 0.5 / highlight 1 / sheen 0.13 / blur 0 / saturation 1.5），全分辨率采样 `downscaleFactor=1f`，不叠高光层/不加深底色（第一定律） |

一句话：**新表面默认 `tint = surfaceTint（0.05）`、选中态 `selectedTint（0.32）`、主操作 `primaryTint（0.5）`、`refractionScale=1`；只有底栏本身 `edgeAlpha=0`，页内用 0.85 显形。** chat/chats 封装用的 `secondaryContainer@0.5/0.45` 是「可读 tint」变体，比 canonical 厚，后续统一时以 canonical 为准收敛。

## 3. 按模块 × 组件类统计（调用点出现次数）

| 模块 | Button | IconBtn | FAB | Chip | Tab | Switch | Slider | TextField | Dialog | Sheet | Menu | Snackbar | TopBar | Nav | Card/List | click | Check/Radio | Surface | Glass | 其他* |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| app | 0 | 2 | 4 | 0 | 0 | 0 | 0 | 1 | 0 | 2 | 3 | 2 | 1 | 1 | 1 | 9 | 0 | 3 | 4 | 7 |
| core/ui | 17 | 3 | 0 | 0 | 0 | 3 | 0 | 3 | 4 | 7 | 3 | 0 | 0 | 0 | 5 | 6 | 1 | 5 | 21 | 4 |
| feature/auth | 8 | 2 | 0 | 0 | 0 | 0 | 0 | 5 | 3 | 0 | 0 | 1 | 1 | 0 | 0 | 0 | 0 | 2 | 1 | 1 |
| feature/calls | 16 | 17 | 1 | 4 | 0 | 0 | 0 | 1 | 1 | 3 | 15 | 4 | 1 | 0 | 6 | 7 | 0 | 13 | 0 | 2 |
| feature/chat | 126 | 49 | 0 | 11 | 1 | 4 | 1 | 20 | 18 | 30 | 26 | 10 | 8 | 1 | 26 | 47 | 9 | 28 | 66 | 30 |
| feature/chats | 35 | 22 | 1 | 4 | 2 | 2 | 0 | 2 | 2 | 3 | 11 | 7 | 8 | 2 | 14 | 4 | 4 | 13 | 26 | 27 |
| feature/contacts | 10 | 5 | 0 | 0 | 0 | 1 | 0 | 2 | 1 | 0 | 3 | 4 | 2 | 0 | 4 | 1 | 0 | 5 | 12 | 5 |
| feature/feedback | 5 | 1 | 0 | 0 | 0 | 0 | 0 | 1 | 0 | 0 | 0 | 1 | 1 | 0 | 0 | 0 | 0 | 3 | 0 | 1 |
| feature/media | 43 | 30 | 0 | 3 | 0 | 0 | 2 | 7 | 7 | 5 | 14 | 7 | 5 | 1 | 2 | 8 | 2 | 19 | 0 | 9 |
| feature/miniapp | 12 | 2 | 0 | 0 | 0 | 0 | 0 | 0 | 4 | 0 | 2 | 1 | 1 | 0 | 0 | 1 | 1 | 1 | 0 | 1 |
| feature/profile | 56 | 15 | 0 | 2 | 2 | 3 | 1 | 7 | 20 | 8 | 10 | 3 | 1 | 0 | 6 | 4 | 2 | 13 | 0 | 4 |
| feature/scanner | 4 | 2 | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 2 | 0 | 1 |
| feature/settings | 102 | 12 | 0 | 8 | 0 | 8 | 2 | 14 | 30 | 14 | 13 | 3 | 0 | 0 | 13 | 13 | 4 | 17 | 9 | 12 |
| **合计** | **434** | **162** | **6** | **32** | **5** | **21** | **6** | **63** | **90** | **72** | **100** | **43** | **29** | **5** | **77** | **100** | **23** | **124** | **139** | **104** |

\* 其他 = Date/TimePicker 13 + TooltipBox 21 + Badge/BadgedBox 20 + Scaffold 50（SearchBar/SegmentedButton 为 0，见 §4）。Switch 列含 `CheckSwitch` 封装；Dialog 列含 `ConfirmationDialog`；Sheet 列含 `PingogramBottomSheet`；Menu 列含 `DropdownMenuPopup/DropdownMenuItem`；Surface 列含 `ContentSheet` 25；Glass 列含 `chatGlass/chatsGlass/ChatGlassIconButton/ChatsGlassIconButton`。

## 4. 逐类审计：定义点 / 调用 / 已玻璃 / 接入方式 / 优先级

优先级口径：**本版** = 门面（chats 列表/底栏/顶栏/folder）、聊天（chat）、搜索（全局搜索 + 聊天内搜索 + 通讯录/设置搜索）、新建（chats/create + 新建按钮）、通讯录（contacts）、设置（settings）；**后续** = profile/media/calls/auth/miniapp/scanner/feedback 及深层子页。

| 组件类 | 定义点（自研封装；Material 本体不在仓内） | 调用点（grep） | 已玻璃 / 未玻璃 | 接入方式 | 优先级 |
|---|---|---|---|---|---|
| Button 家族 | 无统一封装；玻璃版 `GlassButton`（`core/ui/glass/LiquidGlass.kt:496`） | **434**：`Button`137 / `FilledTonalButton`56 / `OutlinedButton`2 / `TextButton`239（220 文件；chat126、settings102、profile56、media43、chats35） | 已玻璃：`GlassButton` 生产约 18 处（chat8、contacts6、settings3、chats1、auth1，余为定义/预览）。**未玻璃 ≈434 处 Material 按钮**，是最大存量；其中 `TextButton`239 多为对话框/行内文字钮 | 换玻璃组件：主操作→`GlassButton(tint=primaryTint)`，次操作→默认 canonical tint，文字钮→无 tint/薄 tint 的 `GlassButton`；对话框内的（独立窗口）见 §5 半透明兜底。不要逐个改 434 处，先在高频封装层收口（见下「行/对话框」） | 本版：chat/chats/contacts/settings 内按钮；后续：profile/media/calls/miniapp/auth |
| IconButton 家族 | `GlassIconButton`（:557）；`ChatGlassIconButton`（chat）、`ChatsGlassIconButton`（chats）；`core/ui/component/RoundBackButton.kt`（返回钮，内含 TooltipBox） | **162**：`IconButton`114 / `FilledIconButton`17 / `FilledTonalIconButton`16 / `IconToggleButton`12 / `FilledTonalIconToggleButton`3 | 已玻璃：`GlassIconButton`13 + `ChatGlassIconButton`24 + `ChatsGlassIconButton`5（扣定义约 39 处生产）。未玻璃 162 处 Material 图标钮（chat49、media30、chats22、calls17） | 换玻璃组件：顶栏/悬浮钮→`GlassIconButton`（或 chat/chats 封装，48dp 触控槽不变）；toggle 类需补选中 tint（`selectedTint`）的玻璃 toggle 变体，现无 | 本版：门面顶栏、聊天顶栏/composer、搜索、通讯录、设置顶栏；后续：media/calls/profile |
| FloatingActionButton | `app/ui/NewChatButton.kt`（新建钮，含玻璃版与 FAB 版两路） | **6**：`FloatingActionButton`2（app）、`ExtendedFloatingActionButton`3（app2、calls1）、`SmallExtendedFloatingActionButton`1（chats/create `MemberPickerScreen.kt`） | 部分：新建钮已有 `GlassIconButton` 路径（`NewChatButton.kt:145`），但同文件仍有 FAB 2+Extended 2；calls「发起通话」Extended 1 未玻璃；create 成员选择 SmallExtended 1 未玻璃 | 换玻璃组件：统一走 `GlassIconButton/GlassButton(primaryTint)`，删 FAB 分支或给 FAB 套 `liquidGlass` modifier（FAB 自带 containerColor 需设透明） | 本版：新建（app/chats）；后续：calls |
| Chip 家族 | `GlassChip`（:616，生产 0 调用） | **32**：`AssistChip`10 / `FilterChip`14 / `InputChip`4 / `SuggestionChip`4（chat11、settings8、calls4、chats4） | **全部未玻璃**；玻璃 chip 现成但无人用。注：folder 标签、搜索 sender 等已用 `GlassButton` 自绘 chip 形（`FolderTabs.kt`、`SearchBarParts.kt`），不在此计数内 | 换玻璃组件：`FilterChip`→`GlassChip(selected=…)`（选中 tint 已是 primaryContainer@0.30，宜对齐 `selectedTint` 0.32）；Assist/Input/Suggestion 需给 `GlassChip` 补 icon/删除钮槽位或用 `GlassButton` 自绘 | 本版：chat/chats/settings 内 chip；后续：calls/media/profile |
| Tab 家族 | 自研：`app/ui/PingogramNavigationBar.kt`（底栏页签）、`feature/chats/ui/FolderTabs.kt`、`SearchTabRow.kt`、`core/ui/component/TabHeader.kt`（页签大标题） | **5**：`Tab`4 / `PrimaryScrollableTabRow`1（其余 TabRow 变体 0） | 底栏页签已玻璃（canonical，§2）；folder 栏已玻璃（`FolderTabs.kt` 2 处 liquidGlass）；搜索页签已接入 chatsGlass。Material `Tab`4 处未玻璃（profile2、chat1、chats1） | 加 modifier：给 `Tab` 的 indicator/容器套 `liquidGlass(selectedTint)`，或换自绘玻璃 pill（与 folder 栏同款）；TabRow 容器保持透明 | 本版：门面/搜索已基本完成；后续：profile 页签 |
| Switch | `core/ui/component/CheckSwitch.kt`（全应用唯一 Switch 出口，注释明示） | **21**：`Switch`1（即 CheckSwitch 内部）/ `CheckSwitch`20（含定义，生产约 19；settings8、chat4、profile3） | **未玻璃**，但收口极好：改一处全应用生效 | 换玻璃组件（在封装内）：给 track 套 `liquidGlass` 或自绘玻璃 track+thumb；注意多数行是整行 toggle、Switch 本身 `onCheckedChange=null`，玻璃只做视觉。需新增 `GlassSwitch` 或改造 `CheckSwitch` 内部 | 本版：设置/聊天/通讯录的开关行；一处改造全覆盖 |
| Slider | `GlassSlider`（:747） | **6**：`Slider`6（media2、settings2、chat1、profile1），`RangeSlider`0 | 已玻璃：`GlassSlider` 生产 1 处（设置页玻璃参数，`GlassSettingsSection.kt:174`，内部 8 个参数滑杆共用）。未玻璃 6 处 Material Slider | 换玻璃组件：`Slider`→`GlassSlider`（需核对 valueRange/steps 语义，GlassSlider 现无 steps/离散刻度） | 本版：settings；后续：media/profile/chat 深层 |
| TextField 家族 | 无统一封装；`core/ui/phone/PhoneNumberFields.kt`（手机号）、各搜索框自绘（见 SearchBar 行） | **63**：`TextField`52 / `OutlinedTextField`10（全在 chat）/ `BasicTextField`1（chat composer） | 基本未玻璃：仅搜索框容器套了玻璃（settings/contacts 搜索 `liquidGlass(SearchBarDefaults.inputFieldShape)`、chat 搜索栏、composer pill）。输入框本体（container 色）仍 Material | 加 modifier：容器 `clip+liquidGlass` + TextField `colors` 容器色设透明；composer 的 `BasicTextField` 保持本体不动、只玻璃化外层 pill（已在做）。Outlined 变体先统一成填充式再玻璃化 | 本版：聊天 composer、搜索框、设置/通讯录表单；后续：auth/profile/media 表单 |
| SearchBar | **Material `SearchBar/DockedSearchBar` 调用 0**，全自绘：`feature/chats/ui/SearchScreen.kt`（SearchField）、`feature/contacts/ui/ContactsComponents.kt`（ContactsSearchField）、`feature/settings/ui/home/SettingsSearch.kt`（SettingsSearchBar）、`feature/chat/ui/search/ChatSearchBars.kt`+`SearchBarParts.kt`、各 PickerSearchField（chats/create、settings、app widget、core/ui 国家选择） | 自绘搜索面约 10 处定义（grep `fun *Search*`） | 已玻璃：settings/contacts 搜索框容器、chat 搜索栏按钮组、chats 全局搜索（`SearchScreen/SearchRows/SearchTabRow` 共 9 处玻璃调用）。未玻璃：各 picker 内搜索框（新建成员选择、国家选择、转发选择等） | 加 modifier：统一 `clip(SearchBarDefaults.inputFieldShape).liquidGlass(canonical tint)`，与已玻璃三处同配方；抽一个 core/ui `GlassSearchField` 收口 picker 们 | 本版：全局搜索/聊天搜索/通讯录/设置（大部已做）、新建 picker；后续：其余 picker |
| AlertDialog / Dialog | `core/ui/component/ConfirmationDialog.kt`（确认框封装）、`DeleteDialog.kt`、`DeleteChatDialog.kt`、`core/ui/time/BirthdateDialog.kt` | **90**：`AlertDialog`43 / `BasicAlertDialog`7 / `ConfirmationDialog`40（含定义1）/ 原生 `Dialog`0 | **全部未玻璃**（独立窗口，见 §5） | 半透明玻璃兜底（独立窗口采样不到 backdrop）：`containerColor` 半透明 + 内部按钮换 `GlassButton(sampleBackdrop=false)`；或 overlay 同窗口自绘（大改，见 §5）。先改 `ConfirmationDialog` 一处覆盖 settings/profile 38 处调用 | 本版：settings/chat/chats/contacts 的确认框；后续：profile/media/miniapp/auth |
| ModalBottomSheet | `core/ui/component/BottomSheet.kt` 的 `PingogramBottomSheet`（全应用唯一出口，注释明示） | **72**：`ModalBottomSheet`1（即封装内部）/ `PingogramBottomSheet`71（外部调用 68；chat30、settings14、profile8、media5） | **全部未玻璃**（独立窗口）；个别 sheet 内部按钮已玻璃（如 chat 转发/附件 sheet 内 `GlassButton`，但那是采样不到 backdrop 的兜底形态，需核对 `sampleBackdrop` 是否关） | 半透明玻璃兜底：在 `PingogramBottomSheet` 一处设 `containerColor` 半透明 + drag handle 玻璃化，68 处全覆盖；sheet 内按钮 `sampleBackdrop=false`。overlay 同窗口方案见 §5 | 本版：chat/settings/chats 的 sheet；一处改造全覆盖，后续模块自动受益 |
| DropdownMenu 家族 | 无统一封装；菜单容器实际是 `DropdownMenuPopup`（Material3 实验 API），`DropdownMenu` 本体仅 4 处 | **100**：`DropdownMenuPopup`37 / `DropdownMenuItem`57 / `DropdownMenu`4 / `ExposedDropdownMenuBox`2（chat26、calls15、media14、settings13、chats11） | **全部未玻璃**（Popup 独立窗口）；chat 消息菜单已有自绘玻璃尝试（`MessageActionsMenu.kt`、`MoreMenuGroups.kt` 各有玻璃调用，属 overlay/兜底形态） | 半透明玻璃兜底：`DropdownMenuPopup` 的 `containerColor`/shape 统一半透明 + 描边；或抽 core/ui `GlassMenuPopup` 封装收口 37 处。Exposed 型（国家选择、AI 编辑）同理 | 本版：chat/chats/contacts/settings 菜单；后续：calls/media/profile/miniapp |
| Snackbar | 无统一封装；`app/ui/AppLinks.kt:303` 唯一显式 `Snackbar(` | **43**：`SnackbarHost`42（40 文件）/ `Snackbar`1 | **全部未玻璃**。注意 SnackbarHost 在同窗口（Scaffold 内），**能**采样 backdrop，是少数可真玻璃的悬浮面 | 加 modifier / 换玻璃组件：给各 `SnackbarHost` 传自定义 `snackbar = { GlassPanel 包 Snackbar }`，或抽 core/ui `GlassSnackbarHost` 收口 42 处；真折射（同窗口） | 本版：门面/聊天/搜索/通讯录/设置 host；收口后全覆盖 |
| TopAppBar 家族 | `core/ui/component/TabHeader.kt`（页签大标题，非 TopAppBar）；各 feature 自绘顶栏（chat `ChatTopBar.kt`、chats `ChatListTopBar.kt` 等） | **29**：`TopAppBar`28 / `CenterAlignedTopAppBar`1（settings 为 0，用 TabHeader/自绘） | 顶栏容器本身未玻璃（多为透明/`surfaceContainer` + `ContentSheet` 圆角内容区）；顶栏**按钮**已大量玻璃（门面/聊天/通讯录）。即「栏不玻璃、钮玻璃」现状 | 加 modifier（谨慎）：顶栏若玻璃化需与 `ContentSheet` 的 surround 色协调，避免双层；建议维持容器透明、只玻璃化按钮与悬浮 pill，滚动后出现的栏底色用半透明 canonical tint | 本版：门面/聊天/通讯录顶栏按钮（大部已做）；后续：media/calls/auth/miniapp 顶栏 |
| NavigationBar 家族 | `app/ui/PingogramNavigationBar.kt`（悬浮胶囊底栏，自研）、`PingogramApp.kt` 的 `NavigationSuiteScaffold`（宽屏 rail） | **5**：`HorizontalFloatingToolbar`4 / `NavigationSuiteScaffold`1；Material `NavigationBar/NavigationRail/Drawer` 全 0 | 底栏已玻璃（canonical，§2）；宽屏 rail（`NavigationSuiteScaffold`）未玻璃；`HorizontalFloatingToolbar`4 处（chats2、chat1、media1，选图/选择工具栏）未玻璃 | 底栏勿动；rail 加 `liquidGlass` modifier 或半透明底；FloatingToolbar 套 `liquidGlass`（同窗口，可真折射），内部按钮换 GlassIconButton | 本版：底栏完成、chats/chat 工具栏；后续：rail、media 工具栏 |
| 卡片行 Card/ListItem | 无统一卡片封装；行多自绘：`SettingsRow`（settings，89 处调用/42 文件）、`ContactRow`（contacts）、chat/chats 列表行自绘 | **77**：`Card`8 / `ListItem`69（chat26、chats14、settings13） | 部分：contacts 行、settings 账号卡、chats 搜索行已玻璃；`ListItem`69 与 `Card`8 本体未玻璃（container 色）。自绘行（SettingsRow 等）不在此计数，是更大的面 | 加 modifier：行容器 `clip+liquidGlass`（低 refractionScale、薄 tint，避免整列折射掉帧；长列表优先半透明+描边假玻璃，如 `chatGlassBubble` 配方）；先改 `SettingsRow` 一处覆盖设置 89 处，再改 contacts/chat 行封装 | 本版：设置行、通讯录行、搜索行、聊天列表行；后续：profile/media/calls 行 |
| clickable 等 | —（modifier，无定义点） | **100**：`clickable`59 / `combinedClickable`7 / `selectable`11 / `toggleable`23（chat47、settings13、app9） | clickable 本身无表面；其承载面（行/卡/钮）玻璃与否见各行。注：大量点击面藏在 `ListItem(onClick)`、`SettingsRow`、自绘行内部，grep clickable 会低估真实可点面 | 不单独改：随承载面一起玻璃化；无承载面的裸 clickable（纯文字/图标可点）补 `GlassButton/GlassIconButton` 表面 | 随承载面优先级 |
| Checkbox / RadioButton | 无封装 | **23**：`Checkbox`10 / `RadioButton`13（chat9、chats4、settings4） | **全部未玻璃** | 换玻璃组件或保留：勾选框面积小，玻璃收益低；可做玻璃底座（圆角方/圆 `liquidGlass` + 对勾），或与 Switch 一并做 `GlassCheck`。建议低优先 | 后续（本版仅设置/新建选择页顺手） |
| SegmentedButton | — | **0**（三变体全 0） | 无此面；分段选择现用 chip/folder pill 自绘且已玻璃 | 无需接入；新需求用 `GlassChip` 组 | — |
| Surface / ContentSheet | `core/ui/component/ContentSheet.kt`（页面内容圆角 sheet，25 处调用） | **124**：`Surface`99 / `ContentSheet`25（chat28、media19、settings17、chats13、calls13） | `Surface` 本体未玻璃（多为容器/卡片底）；`ContentSheet` 是整页内容面，**不应**整面折射（性能+可读性），保持 `surface` 实底 | 选择性加 modifier：小面积悬浮 Surface（pill/横幅/迷你播放器）→`GlassPanel`；大面积/整页 Surface 保持实底，只玻璃化其上的按钮。逐处判面积，不要一刀切 | 本版：门面/聊天悬浮 pill 与横幅；后续：media/calls/profile 的 Surface |
| Date/TimePicker | `core/ui/time/BirthdateDialog.kt` | **13**：`DatePicker`4+`DatePickerDialog`4 / `TimePicker`3+`TimePickerDialog`2（chat7、settings4、core/ui2） | 未玻璃（对话框独立窗口） | 半透明玻璃兜底：对话框 `containerColor` 半透明 + 按钮玻璃兜底；选择器本体保持 Material | 本版：chat 搜索日期/定时发送；后续：settings |
| Tooltip | `RoundBackButton` 内含一处 | **21**：`TooltipBox`21（chat7、chats7） | 未玻璃（Popup 独立窗口） | 半透明玻璃兜底：tooltip 容器半透明+描边；收益小 | 后续 |
| Badge | — | **20**：`Badge`19 / `BadgedBox`1（chats10、chat7） | 未玻璃（实色小圆点/数字） | 保持实色（可读性）；至多描边高光，不折射 | 不做 |
| Scaffold | — | **50**（49 文件） | 容器透明/主题底，非玻璃面 | 不玻璃化；它是 SnackbarHost/顶栏/底栏的宿主，玻璃在子面 | — |

## 5. 独立窗口面：采样不到 backdrop 的方案

原理：`LocalGlassBackdrop` 记录的是主窗口导航内容区的 layer（`PingogramApp.kt:256-266`）。`AlertDialog/BasicAlertDialog/DatePickerDialog/TimePickerDialog`、`ModalBottomSheet`、`DropdownMenuPopup/DropdownMenu/ExposedDropdownMenuBox`、`TooltipBox` 都在**独立窗口**（Dialog/Popup window）里组合：即使 CompositionLocal 能传过去，`drawBackdrop` 采样的 layer 不在同一窗口，折射画不出来（`feature/chat/ui/ChatGlass.kt` 头注释已明确此结论，现状做法是 `sampleBackdrop=false`）。硬开采样只会得到空白/错位表面。

两条路线：

| 方案 | 做法 | 适用 | 代价 |
|---|---|---|---|
| **A. 半透明玻璃兜底（推荐先行）** | 容器 `containerColor` 设半透明（canonical tint 加厚版，如 `surfaceContainerHigh@0.7~0.85` 或 `secondaryContainer@0.5`）+ 描边/高光；内部按钮用 `GlassButton/GlassIconButton(sampleBackdrop=false)`（走 `liquidGlass` 的渐变兜底分支）。已有先例：`ReactionPicker.kt` 的 `sampleBackdrop=false`、chat sheet 内玻璃钮 | 全部对话框（90）、底部面板（68 外部调用）、菜单（37 Popup）、Picker（6 对话框）、Tooltip（21） | 无真折射，但视觉同族；改动小，封装层一处覆盖一片 |
| **B. overlay 同窗口自绘** | 不用 Dialog/Popup window，改在主窗口 composition 内以 overlay 层渲染（仓内已有 `core/ui/navigation/OverlayNavigator.kt` 的 `OverlayHost/overlay{}` 机制，媒体查看器在用），表面即可 `liquidGlass` 真折射主 backdrop；需自理 scrim、返回键、焦点、无障碍、 predictive back | 只值得给最高频面：chat 消息长按菜单、附件面板、转发面板等门面级 sheet/menu | 大改：每个面要重做进出动画/手势/焦点管理；与现有导航/测试耦合 |

逐处主要文件（按类，括号内为该文件调用数）：

- **AlertDialog 43**：`feature/miniapp/MiniAppDialogs.kt`(3)、`feature/chat/ui/bots/BotButtonDialogs.kt`(2)、`feature/media/ui/MediaDialogs.kt`(2)、`feature/settings/ui/backup/RestoreDialogs.kt`(2)、`feature/settings/ui/unifiedpush/UnifiedPushItems.kt`(2)；其余各 1：core/ui `ConfirmationDialog.kt`（封装内部）、`DeleteChatDialog.kt`、`contactsync/ContactSyncHost.kt`；auth `CodeScreen/RegistrationScreen/DemoDialog`；calls `GroupCallControls`；chat `DeleteMessagesAlert/OpenLinkDialog/actionbar/ChatActionBarHost/bookmarks/BookmarkTagRow/bot/BotCommandConfirmDialog/bots/BotKeyboardSheets/interactions/ReactionRemovalUi/pinned/PinnedMessagesRoute/poll/StopPollAlert/scheduled/ScheduledSheets/secret/SecretChatSheets/suggested/SuggestedPostDialogs/topics/TopicEditorSheet`；chats `create/CreateChatParts`、`downloads/DownloadsDialogs`；contacts `ContactsComponents`；media `story/OwnStoryMenu`、`storyalbum/StoryAlbumEditing`、`storypost/StoryComposeParts`；miniapp `MiniAppConsentDialog`；profile `ProfileDialogs`、`chatinfo/TransferOwnershipDialog`；settings `backup/BackupPasswordDialog`、`cleanup/CleanupSuggestionGroup`、`stickers/StickersScreen`。
- **BasicAlertDialog 7**：chat `composer/ComposerDialogs`、`saved/RenameTagDialog`；media `stickermaker/StickerDialogs`、`storyalbum/AlbumNameDialog`；profile `ui/ProfileNoteDialog`、`notes/ChatNoteDialog`、`chatinfo/community/CommunityRenameDialog`。
- **ConfirmationDialog 40**（改封装一处覆盖）：定义 `core/ui/component/ConfirmationDialog.kt`；调用集中在 settings(23) 与 profile(15)，如 settings `EditProfileScreen`(3)、`SessionItems/ClearCache/websites/ConnectedWebsitesScreen/twostep/TwoStepVerificationItems`(各2)；profile `chatinfo/InviteLinksScreen`(3)、`chatinfo/ChatInfoDialogs`(3) 等。
- **PingogramBottomSheet 68 外部调用**（改 `core/ui/component/BottomSheet.kt` 一处覆盖）：chat 30（`MessageActionsBottomSheet`、`attach/AttachMenuSheet`、`forward/ForwardBottomSheet`、`share/ShareBottomSheet`、`search/SearchSenderSheet`、`topics/TopicEditorSheet`、`bot/BotCommandsBottomSheet`、`bots/BotKeyboardSheets`、`interactions/MessageInteractionsSheet`、`scheduled/ScheduledSheets`、`secret/SecretChatSheets` 等）、settings 14（`MuteOptionsSheet`、`folders/FolderPickerSheet`、`network/ProxyLinkSheet`、`wallpaper/WallpaperApplySheet` 等）、profile 8、media 5、calls 3、chats 3、app 2（`widget/WidgetReplySheet`、`widget/WidgetChatPickerSheet`）、core/ui 3（`CountryPickerSheet`、`SponsoredMessageSheet`、`ContactSyncHost`）。
- **DropdownMenuPopup 37 / DropdownMenu 4 / ExposedDropdownMenuBox 2**：Popup 分布 calls7、chat7、media6、settings5、chats4、profile4、contacts1、miniapp1、app1（`app/ui/AccountMenu.kt` 账号菜单）、core/ui1（`CallButtonMenu`）；`DropdownMenu` 本体在 chat `composer/ComposerButtons`、`ai/AiEditorParts`、`SelectionSaveMenu` 与 chats `downloads/DownloadsDialogs`；Exposed 在 core/ui `phone/PhoneNumberFields` 与 chat `ai/AiEditorParts`。`DropdownMenuItem`57 处随容器一起兜底，不单独改。
- **Picker 对话框**：`DatePickerDialog` 在 core/ui `time/BirthdateDialog`、chat `search/SearchDateDialog`、`export/ChatExportDates`、`composer/ComposerDialogs`；`TimePickerDialog` 在 settings `notifications/DailyDigestGroup`、`focus/FocusEditParts`。
- **TooltipBox 21**：chat7、chats7 为主，定义侧 `core/ui/component/RoundBackButton.kt` 一处。

## 6. 已玻璃清单（生产面，按模块）

- **app（4）**：底栏胶囊+选中指示器（`PingogramNavigationBar.kt` 2，canonical）、新建钮（`NewChatButton.kt`）、代理页面板（`ProxyScreen.kt` GlassPanel）。
- **core/ui（21，含定义/预览）**：玻璃组件本体与预览；生产面靠各 feature 调用。
- **feature/chat（66）**：顶栏钮/菜单钮、composer pill 与图标钮、搜索栏、置顶栏、录音栏、跳转钮、选择工具栏、反应选择、附件/转发 sheet 内钮、日期 pill、频道/加入钮等（`ChatGlass.kt` 封装 + 30 处 `chatGlass` + 24 处 `ChatGlassIconButton`）；气泡为半透明假玻璃（`chatGlassBubble`）。
- **feature/chats（26）**：顶栏/搜索钮、folder 栏、全局搜索框/行/页签、新建页行与钮、下拉快捷钮（`ChatsGlass.kt` 封装 + 11 处 `chatsGlass`）。
- **feature/contacts（12）**：搜索框、联系人行、同步卡片与按钮、顶栏钮。
- **feature/settings（9）**：账号卡、玻璃参数区（面板+滑杆）、设置搜索框/钮。**设置子页的 102 处 Button、89 处 SettingsRow、8 处 CheckSwitch 尚未玻璃**，是本版最大缺口。
- **feature/auth（1）**：`AuthProgressScreen` 一处 GlassButton。
- **零玻璃模块**：calls、media、miniapp、profile、scanner、feedback（合计 Button 133、IconButton 66、Menu 41、Dialog 34、Sheet 16 处未玻璃，属后续阶段）。

## 7. 接入顺序建议（本版 → 后续）

1. **封装层一处覆盖一片**（性价比最高）：`CheckSwitch`（Switch 全应用）、`PingogramBottomSheet`（68 sheet 半透明兜底）、`ConfirmationDialog`（38 调用）、`SettingsRow`（设置 89 行）、抽 `GlassSnackbarHost`（42 host，真折射）、抽 `GlassMenuPopup`（37 菜单兜底）、抽 `GlassSearchField`（picker 搜索框）。
2. **本版面逐个换组件**：settings 子页 Button/TextButton→GlassButton、chat 剩余 Material Button/IconButton/Chip、chats/create 的 FAB 与表单、contacts 表单与菜单。
3. **补玻璃组件缺口**：GlassChip 生产启用（对齐 selectedTint）、玻璃 toggle 图标钮、GlassSwitch（或改造 CheckSwitch）、GlassSlider 支持 steps。
4. **后续阶段**：profile/media/calls/miniapp/auth/scanner/feedback 全面换组件；宽屏 rail 玻璃化；overlay 同窗口方案只评估 chat 消息菜单/附件面板两个最高频独立窗口面。
5. **不做/慎做**：Badge 保持实色；`ContentSheet`/整页 Surface 不折射；长列表行用半透明假玻璃而非逐行 drawBackdrop；底栏 canonical 参数勿动（§2）。

## stage2.2 状态更新（2026-12-21）
- 页内玻璃采样层改 pastel aurora + ContentSheet 半透明（sheet 0.80 /
  surround 0.60），删饱和 primary/secondary 光晕蓝洗；文件夹 tint
  收回 canonical（surfaceTint 0.05 / selectedTint 0.32），
  IN_PAGE_EDGE_ALPHA 0.22。底栏玻璃参数不动，宽度 400→368dp。
- 视觉自检 workflow `glass-selfcheck.yml` 新增；contacts record 成功，
  chats/app screenshot test 被既有 stale 测试编译错误挡住
  （ChatListProxyButtonTest openProxies、PingogramNavigationBarTest
  BarNewChatButton），待清理后才能全量自检。

## Stage 3 更新（2026-12-21）
中央收口已玻璃：PingogramBottomSheet（全部 sheet，独立窗口半透明兜底）、
ConfirmationDialog/DeleteChatDialog、AlertDialog 容器半透明 47 处、
DropdownMenuGroup 玻璃面板 43 处（独立窗口兜底）、CheckSwitch→miuix Switch、
设置行（SettingsListItem/SwitchPreference/ArrowPreference 玻璃）、profile
ActionPill/信息行、投票按钮、回到底部钮、三点菜单单块面板。
仍存量：各 feature 直用 Material Button/TextButton/IconButton/Chip/TextField
调用点（长尾），后续阶段逐模块收口；独立窗口（菜单/面板/对话框）均为
sampleBackdrop=false 半透明玻璃兜底，已逐类标注。


## Stage 3.1 收口（2026-12-21）

主清单 1194 处生产调用：已玻璃 1194、剩余 0。剩余 149（AlertDialog 50/Snackbar 43/TopAppBar 34/Dropdown ~13/Secure+Basic TextField 9）经 GlassMaterial/GlassMaterial2 别名包装中央玻璃化；独立窗口半透明玻璃兜底（sampleBackdrop=false，同 GlassParams 滑杆）。写死 refractionScale/edgeAlpha 例外全部删除。详见 STAGE3.1.md。

## Stage 3.2 口径外收口（2026-12-21）

stage3.1 的 1194 口径外五类已收口，实现在 `core/ui/glass/GlassMaterial3.kt`，调用点 import 别名指向它（Material 名保留）。**性能口径：本轮全部 `sampleBackdrop=false` 便宜半透明玻璃**（tint 语义色 × tintScale 滑杆 + sheen + highlight 高光边，同 GlassParams 滑杆），不逐卡/逐指示器跑 `drawBackdrop` lens；只有悬浮底栏等手放悬浮控件真折射。

| 类 | 总数 | 已玻璃 | 排除 | 剩余未玻璃 | 做法 |
|---|---:|---:|---:|---:|---|
| Surface | 98 / 83 文件 | 83（别名 81 + CallScreen 显式 GlassMaterialSurface 2） | 15 | 0（排除外） | 语义色转半透明 tint（alpha 上限 0.55，对话框级 tonalElevation 面 0.82 同 AlertDialog 口径），尊重调用点 shape（搜索胶囊/圆形/分段角），未指定 shape 统一 GlassRowShape 20dp；tonal/shadow elevation 去掉；MiniApp 底栏贴边显式 RectangleShape |
| LoadingIndicator | 61 / 54 文件 | 61 | 0 | 0 | 玻璃圆底托（selectedTint 半透明+高光边）垫在 morph 多边形后，底托随指示器自身尺寸、居中 Box 承接 fillMaxWidth/align/weight/animateItem 等 modifier 语义；指示器颜色不动（按钮内保持 content color） |
| LinearWavyProgressIndicator | 36 / 31 文件 | 36 | 0 | 0 | 指示器自身 bounds 内画玻璃胶囊底托（无额外布局节点）；wave/track 颜色不动（音频/清单 accent、录音电平透明 track 是语义色） |
| Tab | 1（SearchTabRow） | 1 | 0 | 0 | 选中态玻璃指示器本已存在（随 pager 布局相位滑动的 chatsGlass 玻璃 pill）；GlassMaterialTab 透传不叠第二层，避免双 tint、整槽描边与滑动跳变 |
| HorizontalDivider | 12 / 8 文件 | 12 | 0 | 0 | 线色 alpha 跟 tint 滑杆（下限 0.45 防功能分隔线消失）+ 中部 sheen 高光渐变 + 顶部高光发丝线，跟 sheen/highlight 滑杆 |

Surface 排除 15 处逐类：@Preview/预览基础设施 9（PingogramPreview 包装 1、StartCall/InvitePeople/PollVoters/Focus/ProfileMusic×2/MakeSticker/StoryPeople 预览 8）、Color.Transparent 容器 3（Composer ChatBottomBar 1；Contacts/Settings 搜索框 2 本已 liquidGlass modifier + 透明色，不叠第二层）、整屏背景 2（CallScreen/GroupCallScreen fillMaxSize，CallScreen 内 OverlayPill 与 SelfView 卡已显式玻璃化）、演示横幅 1（DemoBanner，正式版取消）。生产内的模拟预览面（壁纸预览/主题预览气泡/欢迎预览等）按字面口径已玻璃化，未排除。

同轮性能取舍：`glassRow()`（GlassMaterial.kt，ListItem/设置行等全宽行）改 `sampleBackdrop=false`——每行全宽 lens 是滚动卡顿主因之一；tint（surface 0.38）不变，fallback 半透明玻璃+高光边，同滑杆驱动。行/卡/指示器不再真折射是明确取舍，真折射只留悬浮层。

注：仓内仍有约 30 处这五类组件的无调用残留 import（多为 KDoc 链接引用），非调用点，不计入剩余。
