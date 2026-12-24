# Stage 7.7 — 话题进入整页空白（审计优先，小修）

本地无 Java/Android SDK：未编译、未真机验证，靠 CI + 真机验收。只改本地源码，未推送。

特皮 2026-12-24 12:12 截图（原话：有低概率这样）：进入 forum 话题
「讨论版」后消息一条都不显示，只有壁纸、日期胶囊「今天」、搜索钮、
typing 指示和输入框，无转圈、无错误。退出再进可恢复。特皮随后改指示：
查源码，没什么大问题就不用修——本版审计优先，结论为明确缺陷、低风险
小范围，修；其余候选只加日志不改逻辑。

## 审计结论：不是空窗口，是列表被 alpha 0 藏住

- UI 状态判定在 ChatViewModel.kt ChatItemMapper.content()：消息非空才
  Content；真空窗口只会落 Empty（插图文案）/Error（重试）/Loading
  （900ms 后中央圈）。日期胶囊+搜索钮只在 Content 分支渲染
  （ChatScreen.kt ChatBody），且胶囊日期取自列表 visibleItemsInfo。
  症状有胶囊无圈无错误 ⇒ 当时必是 Content、items 已布局、列表动过，
  只是消息不可见。typing/输入框在列表外，不提供区分信息。
- 根因：hideUntilAnchored（MessageJumpState.kt）把列表 alpha 置 0，
  直到 movedToAnchor == anchor.id。置位路径 FollowListAnchor 等
  snapshotFlow { layoutInfo }.first { laidOutAnchor == anchor.id }，
  而 laidOutAnchor 是普通 var、非 snapshot state：写它不唤醒等待者，
  谓词只在 layoutInfo 变化时重评。provisional 渲染后 fill 换 target
  锚点（local-open count=0 → history-first shown=12 正是这个形状），
  若这次 measure 布局结果与上次相等，snapshotFlow 不再发射，effect
  永久等待，alpha 永久 0。整条隐藏路径无任何超时终局。同类门
  （EnterSettled、pushInFlight）都有 700ms 终局，唯独这个没有。
- 次级同类：moveTo 的 scrollBy 被触摸/新滚动取消时 onPlaced 不调用，
  effect 已死、锚点不变不重启，同样 alpha 终局。
- 竞态触发：Message 或带未读分隔线的 Unread 锚点（Newest 不隐藏）+
  provisional 二次锚定/同布局 measure + layoutInfo 相等抑制；7.6 的
  settled 门与守卫种子增加了「列表活着时 anchor 切换」的窗口，暴露
  了这个既有缺陷。退出重进恢复 = 新 anchor id 绕开卡死锚点。
- 逐项排除：local-open count=0 是话题消息不在全群最新 50 条的预期
  行为；过滤滤空/reachedStart 误真落 Empty；reachedEnd 误判只影响
  补页；fill 失败静默时 provisional 消息仍在屏；7.6 分页延后只影响
  边缘页补齐；守卫拦截 Error/NotFound 停在旧消息非空白；防连点/
  单飞只吞打开停留在列表。无一能产生症状组合。

## 修 / 不修

修（明确缺陷 + 低风险小范围，单文件逻辑）：
- MessageJumpState.kt：laidOutAnchor 改 mutableIntStateOf，等待的
  snapshotFlow 直接读它，根治 missed-wakeup；等待加 1500ms 超时终局，
  超时强制 movedToAnchor 显形并记 empty-window 日志，moveTo 照常
  续跑纠正位置；moveTo 被取消时先解除隐藏再抛。
- ChatRoute.kt：first-content 日志补 items= 计数、spinner-guard 补
  keptItems=，下次同类反馈一眼区分「Content 藏住」与「真空」。

不修（只记日志/留待实锤）：
- 真空窗口自愈补载：代码缺口真实存在（maybeCatchUp 空窗 break、
  loadNewer 空窗无操作、空列表永不报 near），但到达需删除竞态等极
  低概率路径且与本次症状矛盾；改分页不变式回归风险中、收益未证。
  本版 empty-window 日志（target/items/visible）可归因，再现再议。
- 开窗分页延后重评漏触发、守卫陈旧装死、防连点吞打开、Empty 无
  重试：均与症状不符或改动回归风险大于收益，不改逻辑。

## 日志（OpenChatLog，无内容/ids/密钥）
- 新增 empty-window anchor-timeout target=message|unread|newest
  items=<n> visible=<n>（超时显形时记）。
- first-content 补 items=，spinner-guard 补 keptItems=。

## 回退点
- MessageJumpState.kt 三处（snapshot state、超时、取消解除）删恢复
  7.6 行为；ChatRoute.kt 日志字段删恢复原格式。独立可回退。

## 真机验收
1. 反复进出「讨论版」等话题/群聊 20 次（含未读话题、快速进出）：
   无整页空白、无重影、无圈；搜索跳转/未读锚点定位与高亮正常。
2. 真空会话（新群无消息）空状态文案正常显示，不误报。
3. 导出日志：正常打开有 first-content items=>0；若再现空白，
   empty-window 行可直接归因（有此行=锚点超时已自愈显形）。
4. 7.3 转圈守卫、7.5 吐司守卫、7.6 话题转场、评论三态、角标、
   横滑、保活不回归。

## 编译风险 / 未验证
未编译。自查：2 文件重复 import 无、括号平衡全过、无新增冗余判空、
行宽 ≤120。
风险：snapshotFlow 内读 mutableIntStateOf 与 Pair 解构、withTimeoutOrNull
import、measure 期写 snapshot state（laidOutAnchor 只被 effect 读、不进
composition，不应引发重组）；detekt 格式。
未验证：全部真机项待验；laidOut miss 确切时序未经真机日志实锤，
根治+超时兜底双覆盖；真空窗口自愈未做（见不修理由）。

## 追加（2026-12-24 12:15 特皮两张截图）：完整文件名

原话：另外对话里面文件显示不全，可以在下面的菜单里面加上显示完整文件名；
共享媒体这几页也是包括链接之类的，反正这个界面里都要做。

- 长按菜单新增「显示完整文件名」：仅有文件名的消息出现（Document 的
  fileName；Audio 的 fileName，为空时 title），位置在「转发」之后、
  「收藏」附近。点后玻璃弹窗（GlassMaterialAlertDialog，同 OpenLinkDialog
  形制）全显文件名：换行多行不截断、可选中、超长滚动；「复制文件名」
  复制并按既有 copiedNotice 规则提示（Android 13+ 系统确认，之前小胶囊），
  「关闭」/点外/返回关闭。弹窗状态挂在 ChatEffects / 置顶页 PinnedEffects，
  不随菜单关闭消失；置顶页长按菜单同款可用。无文件名的消息（文本/照片/
  视频/语音等）菜单不变。受保护内容同样可看可复制文件名（名字本就可见，
  只是被截断），不涉及转发/保存权限。
- 共享媒体各页签：文件/语音/音乐行标题与副行（表演者/时长/大小+日期）
  去掉单行省略，换行全显、行高自适应；链接行标题、描述全显，描述与
  地址不同时另起一行全显完整链接。照片和视频/GIF 是图片网格无文件名
  文字，不变。canonicalGlass 玻璃行样式不变。
- 改动：MessageActionsUiState（新 action）、ChatEvent/ChatEffect
  （ShowFileName，toString 不带名字）、ChatMessageActions（actionsOf
  插入点、showFileName、Message.fileName）、ChatMessageEvents、
  MessageActionsBottomSheet（label/icon/eventFor）、FileNameDialog（新）、
  ChatRoute（ChatEffects 弹窗状态）、pinned/PinnedMenu、
  pinned/PinnedPageEffect、pinned/PinnedMessagesRoute、
  profile/SharedMediaRows、chat strings（en/zh 各 2 条）。
- 回退点：删 ShowFileName action 及其事件/效果/弹窗接线、恢复
  SharedMediaRows 的 maxLines=1+Ellipsis 即回 7.7 空窗口版。
- 真机验收（追加）：1) 长按长名音频/文件消息，菜单有「显示完整文件名」
  且在转发/收藏附近，弹窗文件名换行全显，复制后粘贴核对完整；
  文本/照片消息菜单无此项。2) 共享媒体音乐/文件/链接页长名换行全显
  无省略号，链接页能看到完整链接，行高自适应不重叠，滚动正常。
  3) 置顶页长按文件消息同样能看完整文件名。
- 编译风险（追加，未编译）：新 enum 的穷举 when（label/icon/eventFor/
  ChatEffects 已补；selection toolbar 有 else）；FileNameDialog 的
  userContent/windowMargin/玻璃弹窗签名照 OpenLinkDialog；ChatRoute 与
  PinnedMessagesRoute 新增 remember 状态与 scope；SharedMediaRows 删
  TextOverflow import 后无残留引用。自查：12 个 .kt 重复 import 无、
  括号平衡全过、行宽 ≤120、无新增冗余判空。
