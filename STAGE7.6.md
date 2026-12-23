# Stage 7.6 — 话题入口转圈残留 + 转场重影叠页

本地无 Java/Android SDK：未编译、未真机验证，靠 CI + 真机验收。只改本地源码，未推送。

特皮 2026-12-24 01:09 录屏（原话：消息不会延迟可以秒刷，但是这只是概率，
概率比较小，这个就是碰到了）：forum 话题列表（15 个话题）点进「讨论版」，
消息秒渲染，随后出现转圈且页面多层半透明叠加（话题列表/聊天页/搜索图标）
数秒。抽帧核实：约 3 秒消息已渲染，3.5 秒起日期胶囊/搜索钮与小圈出现，
4.5 秒起叠页加重。

## 根因

### 转圈（小圈实锤，中央大圈剩余路径封死）
- 话题与普通聊天共用 ConversationRoute/ChatWindow，差异在数据层：
  `HistoryPages.localOpening` 对话题/讨论串永远不证明 reachedEnd
  （7.2 有意，怕 getForumTopic 走服务器），reachedStart 同样未证明；
  话题从未被预取，本地过滤页秒渲染但窗口两端未证明。
- 短话题首帧同时 near 两端（LOAD_MORE_THRESHOLD=20），首帧即触发
  older+newer 自动分页；话题分页走 GetForumTopicHistory 服务器往返，
  >600ms 后 PagesState 小圈出现在下跳按钮上方；newer 自动加载还会
  urgent 取代开窗 fill，拖慢 reachedEnd 证明。未读 1 条锚定未读分隔线、
  最新消息在屏内，near-newest 必触发，与录屏吻合。
  概率性 = 服务器往返是否 >600ms。
- 中央大圈：同一 composition 内 7.3 lastContent 守卫无绕过（thread
  Pending 不 gate、sync 无 UI）。剩余路径：守卫记忆只在 composition
  remember 里，composition 重建后失忆；快速连点话题行再推一个会话实例，
  其中央圈盖在已渲染消息上；Error/NotFound 在 Content 后未被拦截。

### 转场重影
话题列表 → topic 聊天是全 app 唯一没有 cover 守卫的页面切换：
- 普通聊天走 CoveringPanes 盖层：不透明单层、旧页视差 -25% + 暗幕
  0.10、LocalCoverSettled 把重消息压到滑入尾段（≥0.92）才 compose、
  盖层吃掉全部触摸。
- 话题走 ChatPane 内部 seekable AnimatedContent，三样全缺：
  1. 时钟不对：SeekableTransitionState 默认弹簧时钟驱动 fraction，
     子规格 iOS 曲线再叠一层，尾巴拖过 push 时长，旧页迟迟不退场；
  2. settled 门失效：外层 cover 早已 settled，LocalCoverSettled 常真，
     新页消息滑入中途就 compose 并做 Loading→Content 交叉淡化，两页
     玻璃同时采样/重绘，掉帧把转场拉长到秒级，半透明层叠由此而来；
  3. 旧页可点、无单飞守卫：退场页未覆盖条带仍可触摸，连点再 push
     一页进同一转场三页叠加；无暗幕、页面透明区透出下层。

竞态触发条件：快速连点/点中退场条带；话题有未读（锚点滚动出日期
胶囊+搜索钮、角标清零让旧列表重组）；本地无缓存或 thread Pending
（Loading→Content、header 转场中翻转）；媒体气泡重、掉帧拉长弹簧尾；
服务器分页往返 >600ms。

## 改动

### 转圈守卫（4 文件）
- `ChatWindow.kt`：开窗期（fill/sync/catch-up 任一在跑）near-end 自动
  分页延后不丢弃，三者完成回调 reevaluateNearEnds() 重评；延后后仍未
  到端静默加载（无圈无错误行），到已证明的端不加载；用户拖动后分页才
  显示小圈，静默加载中拖动升级出圈；jump/retry 保持显圈，超时终局
  不变（分页 12s/jump 10s/UI 15s 撤）。新增 topicKind 仅日志用。
- `ChatRoute.kt`：守卫种子改 viewModel.renderedContent（composition
  重建不失忆），渲染 Content 回写 VM；拦截扩到 Loading/Error/NotFound
  （Empty 不拦，真清空显示空态）。
- `ChatViewModel.kt`：renderedContent + noteRendered()；传 topicKind
  （chat/forum-topic/thread/saved-topic/direct-topic）；ListDragged
  转发 window.onUserDragged()。
- `ForumTopicsRoute.kt`：话题打开 500ms 防连点（行点击与创建话题
  effect 共用），拦截记日志。代价：500ms 内返回再开另一话题会被吞一次。

### 转场重影（2 文件，导航/转场层）
- `ChatNavigation.kt`（ChatPane）：pushInFlight 单飞守卫（转场真正
  finished 前不接受新 push，700ms 终局超时防永久失效）；fraction 上
  page 时钟（push320/pop280、CubicBezier(0.32,0.72,0,1)，数值未改），
  子规格同时长线性，曲线只作用一次、预测返回 seek 与手指 1:1；
  LocalCoverSettled 改提供本转场 settled（≥0.92 或 finished，seek 中
  永不 settled），消息滑入尾段填充与普通聊天一致，初始页/双栏/forum
  tabs/收藏 settled 恒真；每页不透明根（surface，极光/壁纸在其上，
  观感不变）；下层暗幕 alpha=0.10×fraction（draw phase 读，不重组）；
  非目标页首帧封锁触摸+语义+焦点；删未用 fadeIn/fadeOut import。
- `SeekableSteps.kt`：可选 specFor(from,to) 时钟参数（默认 null，其余
  12 调用点命名参数行为不变），取消手势 returnTo 补动画同时钟；
  isSeeking 改 snapshot state；新增 fraction/isFinished()/isSettled()。

代价：转场 320ms 内点 thread/下一话题被忽略（单飞，与 iOS 一致）；
pop 期间点已露出下层页可能被封锁吃掉（≤280ms）；消息改为滑入尾段
填充，不再秒渲染满屏。进入页左缘影仍缺（既有规格差距，非重影成因，
本次未加避免 backdrop 采样坐标风险）。

### 日志（OpenChatLog，与普通 open 同格式，无内容/ids/密钥）
- open-start/history-first/local-open/behind-cache/cold-open/
  background-sync/catch-up/older-page/newer-page 全部加 kind=；
  新增 page-indicator（edge/source=user-drag|user-paging|jump-*）、
  page-silent（source=opening-auto-deferred|opening-auto-silent，每边
  一次）、spinner-guard（source=loading|error|not-found-after-content）、
  first-content（话题打开耗时）、central-spinner（真出现中央圈时）、
  topic-open（source=rapid-tap-debounced）。

## 回退点
- 转圈：ChatWindow 延后/静默分支删恢复首帧自动分页显圈；ChatRoute
  守卫种子改回 remember、拦截收回仅 Loading；防连点删包装恢复直达。
- 转场：ChatPane 恢复默认弹簧时钟+外层 LocalCoverSettled 直通、删单飞/
  暗幕/不透明根/触摸封锁；SeekableSteps specFor 传 null 即旧行为。
各项独立可回退。

## 真机验收
1. 反复进出「讨论版」等话题 20 次（含快速连点、未读话题、短话题）：
   无小圈、无中央圈、无重影叠页，旧页干净退场。
2. 话题内拖到边缘真分页：小圈出现且 ≤15s 撤；到尾不显圈。
3. 普通聊天/讨论串/搜索跳转：消息渲染后中央圈永不复现；冷启动不回归。
4. 预测返回跟手、暗幕同步抬起、取消手势回弹；下一未读话题替换正常；
   双栏详情内话题 push、forum tabs/收藏不延迟。
5. 导出日志含 kind=forum-topic 的 open/first-content/page-* 行；
   若再现圈，spinner-guard/central-spinner/topic-open 行可直接归因。
6. 7.5 吐司守卫/thread 静默、评论三态、角标、横滑、保活不回归。

## 编译风险 / 未验证
未编译。自查：6 文件重复 import 无、括号平衡全过、无新增冗余判空、
新增行 ≤120 列（ChatWindow 两处超长为既有行）。
风险：ChatWindow 新参数默认值与唯一构造点 named arg；invokeOnCompletion
已完成 job 立即执行靠 deferral 检查防误触发；ChatRoute LaunchedEffect
内读 state；when(topic) 穷举四变体；SeekableTransitionState.animateTo
(target,spec)/currentState/targetState 公开 API；slideIntoContainer/
slideOutOfContainer 签名照 PageMotion 现有用法；specFor lambda 类型
推断；ChatPane local fun 捕获委托变量；detekt 格式。
未验证：全部真机项待验；中央大圈确切实例来源（composition 重建 vs
连点第二实例）未经真机日志实锤，两条路径均已封死；话题 localOpening
仍不证明 reachedEnd（多一次静默 newer 加载）；Error/NotFound 被拦截后
话题被删靠既有 onBack 离开，若未触发会停留旧消息，待真机确认。
