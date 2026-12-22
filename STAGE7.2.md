# Stage 7.2 — 实时刷新慢（typing 秒到、新消息不进列表）

特皮 2026-12-22 18:56 截图+原话：「是不是底层逻辑有问题，用别的tg都是秒刷」。
画面：讨论群「正在输入」已显示，消息停在昨天/早上，下方 17 条未读下跳按钮，
中间挂 loading 圈。

本地无 Java/SDK：**未编译、未真机验证**，静态审计+静态复核。未推送、未盯 CI。

## 链路图与堵点证据

```
TDLib 线程 → inbox 无界队列 → pumpUpdates(Default) → SharedFlow(4096)
  → TdlibUpdateRouter 单 collector → 各仓储 handler inline reduce（快，无 IO/防抖）
  → HistoryCache 窗口 → history flow(flowOn Default, shareIn) → uiState combine → 列表
typing: updateChatAction → 独立小状态 → 标题/气泡（不经窗口）
```

逐段结论：

1. **update 分发不堵**：inbox 无界、router handler 全是纯 reduce/trySend/launch，
   无防抖/批量合并。typing 快证明 TDLib update 已到 app、连接没断。
2. **窗口挡新消息（主犯）**：`HistoryWindow.putting` 在 `reachedEnd=false` 时
   排除比窗口最新消息更新的 live 消息（怕中间缺页，逻辑本身对）。而
   `localOpening`（6.8）恒写 `reachedEnd=false`，开在未读分隔时 around 页
   （30 条 newer）盖不住全部未读也为 false。窗口不到尾时新消息永远不进列表，
   只能等分页 newer——而分页 newer 只在用户滚到窗口最新消息附近才触发，
   或点下跳按钮。
3. **下跳排队（主犯）**：`HistoryLoads` 每 history 一把串行锁、load 不可取消。
   打开时的后台 fill（around 未读分隔；thread 历史无 only-local、必走服务器，
   代理下数秒）占锁期间，点下跳的 `loadNewest`、分页 `loadNewer` 全排队等它，
   圈转满往返——哪怕最新消息已在 TDLib 本地库、localFirst 本可秒答。
   7.1 只修了 around 排队跳过，跨 kind 排队没修。
4. **锚定复核（6.9）**：behind-cache 不重锚定本身没挡消息（history flow 自行
   合并），但 fill 被取代后仍可能 re-anchor 抢跳；superseded 跳转答 success
   后仍 showLoaded。两处已加守卫。
5. **TDLib 同步/连接**：openChat 已在屏幕可见时发送（ChatViewModel.setOpen），
   typing 到达证明推送通道活着；无证据是连接/授权问题，不甩锅网络。代理慢
   放大的是 fill 的服务器往返，而它本不该堵住本地已有的最新消息。

## 改动

- `core/data/.../HistoryLoads.kt`
  - **urgent 取代**：Newest/Around/Newer 的新 load 取代同 history 的其他 load
    （Local 除外）：排队中的跳过 fetch，运行中的取消其 Deferred 释放串行锁
    （TDLib 请求本身不可取消，迟到答案被取消的 continuation 丢弃）。
    被取代的调用方答静默 Success（后台工作不弹吐司、不立即重试）。
  - **localOpening 证明 reachedEnd**：整聊用 `getChat`（TDLib 内存答）核对
    本地最新页是否含 chat 最后一条，是则 `reachedEnd=true`，live 新消息
    首帧起就进窗口。topic/thread 保持 false（其 last 问题可能走服务器），
    靠下面 catch-up 补到尾。
- `feature/chat/.../ChatWindow.kt`
  - **live catch-up**：打开后监听 chat.lastMessage 变化；窗口未到尾且落后
    lastMessage 时静默分页 newer（local first，最多 2 页、窗口 >200 条不补，
    防把正在读的旧上下文挤出 300 上限），补到尾后 update 以 typing 速度
    进列表。opening 三条路径（cache-hit/behind-cache/cold）后也触发一次。
    大缺口仍走下跳 loadNewest（现已取代后台 load，不排队）。
  - 守卫：behind-cache fill 不抢用户已做的跳转锚点；superseded 跳转
    （showMessage/showNewest）不再 showLoaded。
- 日志（`OpenChatLog.live`，代理日志导出可见，无内容/ids/密钥）：
  - `TdlibMessageRepository` 在 store handler 之后注册 UpdateNewMessage
    handler，记 `new-message applied/excluded-not-reached-end windows=n`；
  - ChatWindow 记 `history-newest advanced` 与
    `catch-up pages=n reachedEnd= elapsed=ms`。三段时间戳对照即
    update 到达→窗口→UI 历史流的耗时。

未动媒体 7.0、底栏/玻璃；历史优先无遮罩、已读首屏上报、搜索导航
（7.1 around 跳过逻辑保留）不回归。

## 回退点

- urgent 取代：删 `supersedeOthers` 调用与 superseded 分支（回串行排队）。
- localOpening reachedEnd：改回恒 false。
- catch-up：删 `watchLive/maybeCatchUp` 及三处调用。
- 守卫/日志：独立删除无副作用。

## 真机验收

1. 群里有人发消息：已在底部时秒进列表并自动跟随；typing 与消息同速。
2. 开在未读分隔（未读 >30）：新消息数秒内自行补进（无圈），未读下跳
   计数准确；点下跳直达最新、无转圈等待（不等后台 fill）。
3. 代理慢时进讨论群：历史首帧、typing 秒到、新消息不被 fill 堵住。
4. 往上翻旧消息时来新消息：不抢滚动位置，未读计数涨，点下跳直达。
5. 搜索连点导航、引用/置顶跳转、进群无遮罩、已读徽标及时清不回归。
6. 代理页导出日志含 `[live]` 段，可核 applied/excluded 与 catch-up 耗时。

## 自查 / 编译风险 / 未验证

- 改动 4 个 .kt：重复 import 无，括号/圆括号/方括号平衡全过。
- 未编译。风险：`loads.values` 迭代中取消 load（ConcurrentHashMap 弱一致，
  finally 自删）；取消运行中 load 时 `finishingLoad(null)` 清 loadId 与
  urgent load 的 startingLoad 时序（loadId 核对防误清）；catch-up 与
  loadOlder 分页并发时 Newer 取代 Older，Older 答 success 后 nearOldest
  会再排一页（不丢、只是延后）。
- 未静态确认：thread 窗口 catch-up 的 lastMessage 是整聊的，thread 落后
  判断靠 loadNewer 进展/无进展停；真机看讨论群 catch-up 页数日志。
  TDLib 本地库是否已含最新消息决定 localFirst 是否秒答，日志可证。
