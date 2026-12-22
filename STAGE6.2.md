# Stage 6.2 — 置顶条透不过背景 + ComposerButtons 语法修复

用户截图：置顶消息条不透明浅蓝，看着是玻璃组件但透不过背景，问是不是聊天壁纸原因。
另 CI 挂 ComposerButtons.kt:47 起 Syntax error。

## 根因（是壁纸采样源，不是 tint 厚）
- 置顶条本身没写错：`chatGlass(CircleShape, GlassTint.Surface)`，默认 Half 真采样，
  Surface tint alpha 只有 0.05（顶栏胶囊同档）。
- 问题在采样源：顶栏栈（置顶/语音/关键词/翻译/定时/欢迎）此前画在
  `ConversationSheet` 内容里，该作用域的 `LocalGlassBackdrop` 是 4.6 为气泡设的
  **壁纸专用 backdrop**（只录壁纸层，防气泡自采样）。于是每条 bar 折射的是裸壁纸，
  并把采样结果不透明地盖在身后滚动的消息上——消息永远透不出来；壁纸是纯色
  主题色（截图浅蓝）时，整条就是一块扁平不透明浅蓝，看不出玻璃。
- 5.8 升级的五条 bar（语音/关键词/听读/定时/翻译）同病，且 tint 还是
  `GlassTint.Panel`（alpha 0.62），更厚。采样声明是 Half，但采的是壁纸，
  等于没真生效到消息层。

## 修复
- 顶栏栈移出 sheet 录制层：`ChatScaffold` 把 `ConversationTopBars` 改为录制层
  （`glassContentSource(screenBackdrop)`）的兄弟 overlay，`LocalGlassBackdrop`
  提供 screenBackdrop——采样壁纸+身后消息，与顶栏胶囊/输入框完全同一位置关系，
  Half 真折射。无新增录制层（screenBackdrop 本来就在录 sheet），无壁纸双绘。
- 位置不变：overlay 列从 sheet 起点（innerPadding.top）开始，bar 仍拿 sheet
  content padding（两侧/底部 + small 顶隙）；栈高 `topBarsHeight` 提升到
  ChatScaffold 测量，`MessagesArea` 改收 `IntState` 参数，列表顶 padding 语义不变。
- 五条 bar tint `Panel`(0.62) → `Surface`(0.05)，与顶栏胶囊/置顶条同档；
  置顶条显式写 `sampling = GlassSampling.Half`。
- 5.3「更新中」小胶囊一并进 overlay，采同一 screenBackdrop（此前在录制层内
  采 app 级背景），z 序仍在 bar 栈之上。
- 气泡采样不变：仍在 sheet 内采壁纸专用 backdrop，不自采样。

## ComposerButtons CI 语法修复
- 根因：SendButton 的 KDoc 开头 `/**` 丢失（5.9 改动截断），` * ...` 裸行
  从 47 行起全是 Expecting a top level declaration。补回 `/**`。
- 全文件核：注释嵌套深度归零，`{}` 36/36、`()` 100/100，顶层声明
  SendButton/sendActions/composerActionShapes/longPress/SaveEditButton/
  SendOptionsMenu/SEND_BUTTON_TEST_TAG 完整。

## 改动文件
- feature/chat: ChatScreen.kt（overlay 栈+高度提升）、MessagesArea.kt
  （去 topBars 参数、收 IntState）、pinned/PinnedMessagesBar.kt（显式 Half）、
  keyword/KeywordMatchBarSlot.kt、listen/ListenBar.kt、
  scheduled/ScheduledMessagesBar.kt、translation/TranslateBar.kt（tint Surface）、
  composer/ComposerButtons.kt（KDoc 修复）
- core/ui: component/VoiceChats.kt（tint Surface）

## 风险/验收
- 本地无 Java 靠 CI；触及 9 文件括号平衡已核。
- 验收：置顶条下消息滚动可见、边缘折射壁纸与气泡；纯色壁纸下不再是
  不透明色块；五条 bar 同样透；bar 栈位置/列表顶距与改前一致（首条消息
  不被压、日期胶囊位置不变）；点置顶条/关闭/列表按钮正常；拖放文件、
  长按菜单模糊时 bar 栈随 scaffold 一起模糊；发送按钮长按菜单正常。
