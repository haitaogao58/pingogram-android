# Stage 6.8 — 转圈根治（本地历史首帧渲染，服务器检测全后台）

本地无 Java/Android SDK：**未编译、未真机验证**，静态定位+静态复核。
推送与 CI 由主代理执行。

特皮 17:12/17:13 反馈：装 6.7 后「还是会转」，约三四秒，「他肯定又在
检测有没有消息」。验收标准（原话定版）：先看见历史消息，然后后台后加；
本地历史首帧渲染不等待任何服务器往返，服务器检测/补载全后台、回来增量合并。

## 转圈来源枚举（聊天页全仓）

| 来源 | 触发 | 清除 | 6.7 后仍长转？ |
|---|---|---|---|
| 中央大圈 `ChatBody` Loading → `DelayedLoadingIndicator`(200ms) | `shown==null` / mapper 门 / enter 门把 content 换成 Loading | 历史渲染 | **是，主犯**（见根因 1-4） |
| syncing 胶囊小圈（顶部「更新中」） | `isSyncing`：缓存已显示、后台精确页/sync 在跑 | 服务器返回 | **是**：历史在屏但圈转满整个服务器往返 3-4s，体感=还在加载 |
| 分页圈 `PagesState`（列表顶/底） | 上滑加载更旧/更新、`isFindingMessage/Newest` 跳转 | 分页返回 | 否：边缘小圈、用户主动滚动触发，非遮罩，保留 |
| 气泡内圈 `BubbleMeta` | 消息发送中 | 发送确认 | 否：单条消息状态，保留 |
| 媒体/文件下载圈 | 媒体下载中 | 下载完成 | 否：本版不动（媒体版处理） |
| enter 门 Loading（`untilMessagesShow`） | cover 滑入未 settle（320ms 滑入、0.92 放行、700ms 兜底） | settle/兜底 | 短暂：200ms 延迟圈可能在滑入尾段闪现；本版中央圈延迟 900ms 后不再闪 |

## 真根因（6.7「历史优先」仍有四道隐含服务器门）

1. **只读内存，不读本地库**：`ChatWindow.open()` 的「缓存」只是
   `repository.history().first()` 内存窗口。进程被杀、窗口被淘汰（12 个上限）、
   话题/thread（从不预取）时内存为空 → 直接落到服务器 `loadFor` 全屏转圈，
   哪怕 TDLib 本地库里历史齐全。6.7 从没补本地库优先读取。
2. **预取走服务器且被打开加入**：可见行预取 `prefetchOpening` 向服务器要
   精确页（未读分隔 around，本地页不 span 就丢弃本地等服务器），占历史锁
   跑数秒；点进对话的 `loadFor` 与同一 LoadKey 合并、等它返回。本地历史
   就在设备上，却被服务器检测堵在后面——正是特皮说的「又在检测有没有消息」。
3. **thread 状态门**：讨论群/评论 thread 的 `ChatThread.state` 要等
   `GetMessageThread` 服务器往返才首发，而 chat lookup、history head
   (`combine(history, head)`)、chatSources、people、uiState 全 combine 它：
   本地历史即使已 showLoaded，uiState 也发不出来，中央圈转满往返。
   Forum topic 同理：topic 未到先报 Missing→Failed。
4. **未读分隔门**：`ChatStateMapper` 在 `unreadAfterId==null` 时整页
   Loading；该值等 opening 拿到 chat 才写（thread 时即等服务器），
   已显示的历史被换回转圈。
5. **syncing 胶囊圈**：见枚举表，历史在屏仍转满后台往返。

## 改动

- **本地库优先读**（新 `MessageRepository.loadLocalOpening`，默认空实现；
  `TdlibMessageRepository` + `HistoryPages.localOpening`）：内存为空时读
  TDLib 本地库 `GetChatHistory(onlyLocal=true)` 最新页并本地续读到一屏；
  topic/thread 无 only-local 请求，读整聊本地历史按 `HistoryKey.holds`
  过滤，thread 再读 head 附近本地页合并。独立 `LoadKind.Local`，不与
  服务器 load 合并。`ChatWindow.open()` 内存空→先本地读（2s 上限，磁盘
  非网络）→渲染→精确页后台补。`TopicMessageRepository` 转发 topic。
- **预取本地化**：`prefetchOpening` 只读本地库，永不问服务器；精确页
  是打开后后台 fill 的事。可见行预取/点按预取都不再占锁等服务器。
- **thread 门拆除**：新增 `ThreadState.Pending`，thread 先发 Pending 再
  问服务器；forum topic 未到为 Pending（原 Missing→Failed）；head 流
  `onStart` 发空表，combine 立即首发、head 后到再合并。Pending 时 chat
  按整聊渲染、header/composer 走整聊分支，thread 信息回来增量更新。
- **未读分隔门拆除**：mapper 分隔未知时按无分隔渲染，分隔已知后加入。
- **sync 圈删除**：`isSyncing` 不再置位，顶部胶囊 UI 删除，后台 fill 静默。
- **中央圈延迟 200→900ms**（仅聊天页）：越过 enter 门与本地读，本地有
  历史永不出现中央圈；真冷启动（本地一条没有）900ms 后才出圈，
  10s 超时终局进错误态+重试（6.7 已有，保留）。
- **日志**：新 `core/common/OpenChatLog` 环形缓冲（200 行），记录
  local-open 条数/耗时、history-first 显示耗时、behind-cache/background
  完成耗时、cold-open 圈来源与 spinnerMs；只有计数与毫秒，无内容/ids/密钥。
  代理页日志导出自动带上「打开对话耗时」段。原 `BGlass` Logcat 保留。

已读上报未动（6.7 首屏上报保留）；底栏/玻璃未动；媒体/下载限速未动。

## 回退点

- 本地读：`ChatWindow.open()` 删 loadLocalOpening 分支（回 6.7 内存-only）；
  接口默认实现保留无害。
- 预取：`prefetchOpening` 恢复 around/newest 服务器精确页。
- thread 门：删 Pending 首发、forum 恢复 Missing、head 删 onStart。
- 未读门：mapper 恢复 `unreadAfterId == null` 整页 Loading。
- sync 圈：恢复 isSyncing 置位与胶囊 UI。中央圈延迟改回默认 200ms。
各项独立可回退。

## 验收

1. 重进讨论群/评论 thread：首帧见历史、无圈；thread 信息（标题副题/
   未读数）随后补上，不跳变遮罩。
2. 杀进程冷启动后进开过的群/频道：首帧见本地历史、无圈，新消息后台补进。
3. 列表滚动后点进任意可见对话（预取过）：秒开无圈；代理慢时同样无圈，
   增量消息数秒后自行补进（无「更新中」胶囊）。
4. 首次进从未开过的新群（本地无历史）：短暂无圈→900ms 后小圈→
   消息或错误页+重试，10s 内必有终局，不无限转。
5. 点进有未读频道立刻返回：未读徽标已清（6.7 已读不回归）。
6. 代理页导出日志含「打开对话耗时」段，可核 local-open 条数与耗时。

## 编译风险 / 未静态确认

- 未编译（本地无 SDK）。新接口方法带默认实现，fake/委托不破；
  `transformLatest` 已加 `@OptIn(ExperimentalCoroutinesApi)`；
  `OpenChatLog` 在 core/common，feature/chat 与 app 均已依赖该模块
  （app 显式 implementation，chat 经既有 core.common 引用确认）。
- ChatScreen 删胶囊后若干 import 变未用（警告非错误）。
- thread Pending 期间 opening 目标按整聊未读数决定，thread 未读回来后
  不重新锚定：讨论群整聊/ thread 未读通常一致，若真机见锚点偏差再议。
- forum topic 已删除时 Pending 不再报 NotFound，显示本地历史（topic
  信息永不来）；可接受性待真机确认。
- 本地读仍走历史锁：上一页分页服务器 load 未结束时本地读排队，
  ChatWindow 2s 上限兜底；预取已本地化后此景罕见。
- TDLib 本地库 onlyLocal 对从未打开过的聊天可能为空（真冷启动），
  那时仍走服务器+900ms 后小圈，属预期终局路径。
