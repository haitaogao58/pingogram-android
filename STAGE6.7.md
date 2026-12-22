# Stage 6.7 — 分段按钮 / 角标多角 / 文件夹数字 / 暗色黑印与假玻璃 / 转圈遮罩 / 已读延迟

本地无 Java/Android SDK：**未编译、未真机验证**，全部结论为静态定位。
推送与 CI 由主代理执行。

## 1+2. 分段按钮难看（自动备份 关闭/每天/每周、对比度 标准/中等/高）

- 根因：两处同为设置页 `ChoiceRow` 的 `ConnectedChoices`
  （`feature/settings/.../ui/AppearanceItems.kt`），截图时都是禁用态
  （未选备份文件夹 / 对比度跟随系统）。共用包装
  `GlassMaterialToggleButton`（`core/ui/.../glass/GlassMaterial2.kt`）
  只把 container/checkedContainer 清透明，**disabledContainerColor
  没清**，Material 的灰色 surfaceContainerHighest 方块直接画在玻璃
  胶囊里；且每个选项自带一层 Surface 药丸 + 外层 SettingsSegment
  玻璃，三种形状打架，禁用文字低 alpha，选中态不明确。
- 改动：
  - `GlassMaterialToggleButton`：所有容器态（含 disabled）强制透明；
    禁用时整丸 alpha 0.55 一体变淡，文字保持全强度颜色
    （contentColor 缺省 onSurface、checked onSecondaryContainer、
    disabled onSurface）；新增 `glassEnabled` 开关，外层已有玻璃时
    内层只做 hit target + 标签（仿 6.1 TopAppBar 开关）。
  - `ConnectedChoices` 重做：单层液态玻璃轨道（CircleShape
    canonicalGlass，Surface tint，Half 采样，内 padding 4dp、间距
    4dp）+ 选中项 SelectedStrong 玻璃胶囊指示器（同文件夹标签/
    底栏指示器材质语言）；未选中无独立药丸；禁用整轨 alpha 0.55
    一体变淡、形状不散架。
  - 全仓同类遍历：其他 connected 组（chats/create、ContactFormParts、
    ChatExportForm、InteractionsTabRow、SavedTabs、SharedMediaTabs、
    EmojiPanel 等）都走同一 ToggleButton 包装，禁用灰块根因已在
    包装层统一修；FilterChip 走 chipImpl GlassButton Half，无此病。
- 回退点：ConnectedChoices 恢复旧逐选项药丸实现；包装层恢复不清
  disabledContainerColor（回到灰块，不建议）。
- 验收：备份与恢复页（未选文件夹=禁用、选后=启用）与外观页对比度
  （跟随系统=禁用、手动=启用）两处：单层玻璃轨道、选中胶囊明确、
  未选中文字清晰、禁用整体变淡但形状完整、无灰方块。顺带看其他
  分段组（搜索页签、共享媒体页签）禁用/选中无灰块。

## 3. 消息角标左下角多一块角

- 根因：不是 ThreadButton，是对话列表 `UnreadTopicsBadge.kt` 的
  speech-bubble 尾巴：`Modifier.background(container, speechBubbleShape())`
  （bottomStart extraSmall 小圆角）在玻璃 Badge 的 pill clip **之前**
  绘制，clip 只裁之后的内容，尾巴方角 protruding 成左下黑块。
- 改动：删除尾巴背景与 `speechBubbleShape()`，Badge 直接
  `containerColor=container`（分类到玻璃 tint 角色，与其他行徽标
  一致），干净胶囊、无多余角、无异形阴影。同类角标（回复数/
  浏览数/未读 pill）已查，无第二处尾巴绘制。
- 回退点：恢复尾巴 background 与 shape 函数。
- 验收：有未读话题/评论的对话行角标为干净粉色胶囊，左下无黑角；
  静音/选中行角标颜色正常（注：muted+选中行 container=
  onSecondaryContainer 时 glassTintRole 无匹配落 fallback
  ErrorStrong，是既有问题、其他徽标同，未在本版改）。

## 4. 文件夹标签数字选中消失

- 根因：`FolderTabs.kt` `tabBadgeColors` 选中时返回
  `checkedContentColor to checkedContainerColor`，而
  checkedContainerColor 按设计透明（玻璃指示器才是容器），数字以
  透明色渲染在粉色空胶囊上。另：文件夹按钮内层 ToggleButton
  包装又叠一层 SelectedStrong（选中双层）+ 未选中白色 Surface
  药丸（暗色白字白药丸、文件夹条厚灰框来源之一）。
- 改动：选中/未选中徽标统一 `primary to onPrimary`（与行内未读
  徽标一致，对比足够）；内层 ToggleButton 传 `glassEnabled=false`，
  shell + 选中指示器是唯一玻璃层。`GlassMaterialBadge` 另加兜底：
  contentColor alpha=0 时改 onPrimary，防透明数字再现。已 grep
  全仓，无第二处 `checkedContentColor to checkedContainerColor`
  （搜索页签、收藏夹筛选等带计数徽标选中态无同病）。
- 回退点：tabBadgeColors 恢复按选中态取色；内层恢复 glassEnabled。
- 验收：文件夹条逐个点选，每个标签计数数字都可见（尤其「全部
  对话」选中时）；未选中标签数字正常；暗色下未选中标签文字可读。

## 5. 暗色模式黑印 + 全仓假玻璃遍历

- 总根因：全局壁纸暗色不压暗（`drawCustomBackground` 旧注释
  「Original image, no scrim/darkening (owner rule)」），浅色照片在
  暗色仍是浅图，而 tint/纱/文字全翻暗色：近黑纱压浅图成灰带、
  白色标签在浅图上消失、采样玻璃读作扁平灰/白板。叠加厚 tint
  角色按浅色校准（Row .38/Card .55/Panel .62/TopBar .35/Menu .52/
  Sheet·Dialog .58/SelectedStrong .55/PrimaryContainerStrong·
  Tertiary .6/Inverse .82，暗色 surface 近黑、容器深色，盖没折射）；
  ContentSheet surround 角部方块透过 sheet 圆角成状态栏两角灰色
  四分之一圆、surround 带灰标题区；选中行扁平 overlay
  `selectedContainerColor secondaryContainer alpha .35` 压在玻璃上。
- 改动：
  - `LiquidGlass.kt` `GlassTint.resolve` 暗色感知
    （`scheme.surface.luminance() < 0.5f`）：厚角色暗色 alpha 下调
    SelectedStrong .55→.42、PrimaryContainerStrong/Tertiary .6→.45、
    Error .45→.38、Menu .52→.42、Sheet/Dialog .58→.46、
    Inverse .82→.62、Row .38→.22、Card .55→.34、TopBar .35→.22、
    Panel .62→.40、气泡 .66→.58。**Surface/SurfaceHighest/Selected
    未动（底栏 pill + 指示器观感不动）**；ChatRow .16、Primary/
    PrimarySoft/ErrorStrong/PinnedBar 未动。浅色取值全不变。
  - 自定义壁纸暗色压暗：`drawAurora` 在 `drawCustomBackground` 后
    暗色叠 `Color.Black alpha 0.42`；浅色原图不动。可见层与
    backdrop 记录层同路，采样与可见一致。**与旧「no darkening
    owner rule」冲突**：暗色下浅图不压暗则所有暗色 tint/文字都
    无立足点；真机不喜欢可调 alpha 或删压暗矩形回退（见回退点）。
  - `ContentSheet.kt`：有全局壁纸时 surround 透明（消状态栏角
    灰印 + 标题灰带），无壁纸保持 surfaceContainer .30；sheet veil
    无壁纸 .52、有壁纸浅色 .22/暗色 .14。
  - `ChatListScreen.kt`/`ContactsScreen.kt`：显式 surround .08
    改透明。
  - `GlassMaterial.kt` 3 处 + `SettingsListItem.kt` 3 处扁平
    selectedContainerColor .35 overlay 改透明，选中行改走
    GlassTint.Selected 玻璃 tint。
  - `GlassChip` sampling Fallback→Half（仅预览使用，无性能面）。
- 暗色遍历清单（查了哪些面 / 哪些是假的 / 怎么改 / 保留理由）：
  - 对话列表行 / 通讯录行：ChatRow Half 真折射，本来是真的；
    靠壁纸压暗 + tint 校准受益，不改采样。
  - 文件夹条：shell/指示器真玻璃；假的是内层双层 SelectedStrong
    + 未选中白药丸（第 4 条已去内层）。
  - 设置行与卡片：Half 真折射；厚 tint（Row/Card/Panel）暗色盖
    没折射，已下调；选中行扁平 overlay 已去。
  - 顶栏胶囊与圆钮：真折射；TopBar tint 暗色 .35→.22。
  - 置顶条：PinnedBar 透明度是用户滑杆（默认 0.42），不改。
  - 气泡：Half 真折射；tint .66→.58（暗色）。
  - 菜单/sheet/dialog：Fallback 但身体是模态快照霜化（6.5/6.6），
    保留；Menu/Sheet/Dialog tint 暗色下调。
  - 代理页组件：全 Half canonicalGlass 真折射，靠 tint 校准 +
    壁纸压暗受益。
  - 保留 Fallback：模态快照霜化面；小件 checkbox/radio/badge
    （28dp lens 会彩虹边，stage 4.1 已定）；loading disc/progress
    pill。底栏深色未动（Surface/Selected tint 未改），若真机仍
    觉得假，待特皮确认再动。
- 回退点：resolve 暗色分支整段删除恢复单表；删 drawAurora 压暗
  矩形恢复原图；ContentSheet surround/veil 恢复旧值；overlay
  恢复 .35。各项独立可回退。
- 验收：暗色 + 浅色照片壁纸：状态栏两角无灰印、标题区无灰带、
  文件夹条外框薄且同材质、未选中标签文字可读；对话行/设置卡/
  顶栏/气泡/菜单折射可见不是灰板；切回浅色观感与 6.6 一致；
  底栏观感不变；壁纸压暗程度是否可接受（不喜欢报 alpha 偏好）。

## 6. 进对话转圈很久（先遮罩后加载 → 历史优先）

- 根因链（旧顺序）：`ChatWindow.open()` 先等 `chat.first()`，再要求
  内存缓存**恰好**持有打开目标（`showsTarget`：Newest 须 reachedEnd、
  Unread 须含分隔消息、Message 须含目标），否则 `shown=null` →
  content=Loading 全屏转圈，直到 `loadFor` 网络返回。讨论群是
  thread topic：`HistoryPages.localFirst` 对 topic 无本地优先读、
  必走服务器 `GetMessageThreadHistory`；预取也只预取整聊不预取
  thread。缓存过期/有新消息（未 reachedEnd）、代理慢、无任何超时
  时，内存里明明有历史也全屏转圈；输入中提示走 header 独立更新，
  所以「数据是活的、圈盖住」。叠加 6.5 cover settled 门：
  `rememberEnterSettled` 若 cover 滑入被打断、progress 停在 0.92
  以下，`snapshotFlow.first{}` 永不成立，消息永不渲染。
- 新顺序（历史优先，特皮定性：先看见历史消息，然后后加）：
  1. open() 第一步读内存历史，**非空立即 showLoaded**（锚点猜测：
     已知消息 > 上次位置 > 最新），不等 chat、不等目标判定；
     全屏转圈只剩「本地一条历史都没有」的真冷启动。
  2. chat 到达后算真实目标：缓存已含目标 → 重新锚定 + 后台
     sync（已有小 syncing 胶囊，不遮罩）；未含 → 精确页在已显示
     历史**背后**加载，成功后换锚，失败/超时保留缓存消息，
     不换成错误页/转圈。
  3. 每个等待都有终局超时 10s（chat、待处理 jump、冷加载）：
     有缓存 → 后台 sync 收尾；无缓存 → Error 态（重试会 join
     仍在跑的加载），不许静默卡死。
  4. enter settled 门加 700ms 兜底超时（push 320ms 之后），
     cover 被打断也放行渲染，转圈层不可能残留盖住消息。
  5. 耗时日志 tag `BGlass`：cache 命中与条数、target、冷/热路径
     结果与 elapsed；不含消息内容/密钥/ids。
- 回退点：open() 恢复旧顺序（chat.first → showsTarget → loadFor）；
  EnterSettled 删 withTimeoutOrNull 包裹。各独立。
- 验收：重进开过的群/频道/讨论群秒开见历史、无全屏转圈，增量
  后台补进（顶部小「更新中」胶囊可短暂出现）；首次进大群/讨论群
  转圈只在真无本地历史时短暂出现，10s 内必出消息或错误页；
  转圈期间输入中提示与消息共存正常；快速进出/滑入中途返回再进
  不残留转圈。

## 7. 已读延迟（点进频道立刻返回，徽标不清）

- 根因链：已读上报只由列表可见报告驱动
  （ReportVisibleMessages → MessageViews），而列表要等 shown 置位
  + enter settled 门 + 首帧 layout 才报告；MessageViews 首批虽
  立即发送、后续批次 300ms 间隔，但**关闭时 pending 不 flush**：
  进去立刻返回，待上报 ids 等下次打开才发，徽标必须停留一两秒
  （等渲染+报告+发送全链跑完）才清。
- 改动：
  - `ChatWindow.onFirstShown`：打开目标一决定就上报首屏约 20 条
    ids（最新页/未读分隔后首批/目标消息周围），不等 enter 门与
    首帧 layout；已知消息锚点猜测时更早（缓存一显示就报），
    最新页猜测不提前报（防越过未读分隔多读）。ViewModel 接
    `views::setVisible`，与列表可见报告同一通道、去重。
  - `MessageViews.setOpen(false)` 立即 flush pending（关闭不等
    下次打开）；report 循环复用同一 flush。
  - 第 6 条历史优先本身也缩短已读链：历史秒开 → 可见报告提前。
- 回退点：onFirstShown 传默认空实现；setOpen 删 flush 分支。
- 验收：有未读的频道/群点进去**立刻**返回，未读数字已清；正常
  进入未读徽标及时清、对方已读回执及时变；打开在未读分隔处时
  只清已显示的首批、不把分隔下方未看的整段误清（多于一屏未读
  时徽标应保留剩余数）。

## 编译风险 / 未验证项

- 未编译（本地无 SDK）、未真机验证：全部 7 条。
- `ToggleButtonColors.copy(disabledContentColor=…)` 与
  `ToggleButtonDefaults.colors(disabledContentColor=…)` 参数名：
  material3 1.5.0 判断存在（GlassMaterial.kt 已有同名参数用法），
  未编译确认。
- `tabBadgeColors(selected, colors)` 两参数现未使用：Kotlin 警告
  非错误，保留签名免改调用点。
- ChatWindow 新 open()：`place.left` 自定义 getter 已用局部变量
  避开 smart cast；`messages.subList` 对 ImmutableList 可用；
  Log.i 在 JVM 单测若触及 ChatWindow 会抛 not-mocked（已查无
  ChatWindow/MessageViews 单测）。
- 壁纸暗色压暗与旧 owner rule 冲突，待特皮真机确认 alpha。
- 首屏已读上报的 20 条是近似一屏：大字体/小屏可能略多读几条、
  小字体可能少读，列表可见报告随后补齐；未读分隔场景已按
  「分隔后首批」收窄，仍需真机核剩余徽标数。
