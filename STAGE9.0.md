# Stage 9.0 — newer 错误条 + 话题空白转圈 + 进程毒化自愈

本地无 Java/Android SDK：未编译、未真机验证，靠 CI + 真机验收。只改本地源码，未推送。

特皮 2026-12-25 14:42 三张截图与补充：
1. 讨论版消息已渲染，底部挂「无法加载更新的消息」+重试，typing 正常。
2. 话题页只有置顶条 + 中央转圈，无消息；去别的频道还要转半天、不出消息，
   整页「无法加载消息 / 无连接。请检查你的网络连接后重试。」+重试，置顶条在。
3. 只要本次运行出现就一直出现，后台划掉就好；转圈时后面的消息也能显现；
   后来没清后台自己又好了，很莫名其妙。

## 根因（审计结论）

### newer 内联错误
`loadNewerPage` 失败后 `shownError = pageError.takeIf { indicator || userDragged }`，
而 `userDragged` 一旦拖过永不重置：之后任何自动补载（开窗延后分页、live
catch-up 旁路、near-end 自动页）失败都挂内联错误行在已渲染消息底部。静默重试
只有 3 次且要求 `isNearNewest`，不在底部时一次失败即挂错误。

### 话题空白 + 中央圈 + 整页无连接扩散
- 话题本地开窗只读全群最新 50 条再过滤，话题消息不在其中即 count=0（7.7 已知
  形状），落入冷开窗服务器路径；本地库里的话题历史从未被读。
- 开窗每个等待各 10s（本地读、chat 查询、pending jump、冷加载）串行相加，
  中央圈可挂数十秒；`shown != null` 但 history 为空、未到 start、openError
  又被内容映射忽略时落 Loading 且无终局（7.7 延后的空窗自愈缺口）。
- 本地开窗读（LoadKind.Local）不取代其他 load，排在挂死的服务器 fetch 后面等
  历史串行锁；fetch 内每步各 30s 请求超时（lastMessage 查询 + 分页），一把锁
  可毒化一分钟以上，后续频道开窗/分页全排队，本地历史也不渲染，冷加载失败
  即整页无连接错误。这解释「扩散到别的频道」与「没清后台自己又好了」：
  自愈靠那些 30s 超时逐个过期。
- 分页 load 的 inFlight/indicator 标志无 finally：load 被取消时标志永久残留，
  后续分页直接 return，本进程内永不恢复（杀后台才好）。
- loads 表条目只在 async 块 finally 里删，lazy load 启动前被取消则条目残留。
- 中央圈 Loading 分支无 UI 过期终局；开窗异常结束（无 shown 无 error）也无终局。

## 改动（4 个 .kt）

### ChatWindow.kt
- newer 失败永不挂内联错误：静默退避重试 5 次（2/4/8/16/32s），成功自动补齐
  并记 recovered；只有用户主动拖到底/点重试且全部静默重试仍失败，才发一次
  小胶囊（ShowError，source=user:newer-page）。新请求取代待重试。
- older/newer 分页 job 跟踪 + try-finally 清 inFlight/indicator（仅当前 job 清，
  链式后继接管）；标志残留但 job 已死时下次分页 poison-reset 后照常加载。
- 开窗总预算 12s 覆盖本地读/chat/jump/冷加载，过期落错误态或已显示历史，
  不再各等 10s 串行。
- 开窗结束无 shown 无 error 时补终局错误态（topic-empty opening-ended）。
- 空窗自愈 healEmptyWindow：shown 但 history 空且未到 start 时静默 loadNewest
  最多 2 次，仍空落错误态可重试；真空会话 reachedStart 走空状态不触发。
- onReentered（Started 时）：清毒化分页标志、newerError 转静默重试、shown 为空
  且开窗不在跑时自动重开窗（含整页无连接错误后重进，不用手动重试）。
- history 任意路径落地且开窗已结束/已错误时立即渲染本地历史并后台补载；
  chat 同步更新到达且整页错误时自动重开窗（连接恢复不用手动重试）。
- provisional watcher 30s→60s。
- 日志：newer-fail（failures/attempt/userDriven/nextDelayMs、recovered、
  exhausted）、topic-empty（source=opening-ended|reentered-reopen|shown-empty|
  heal-exhausted|sync-reopen|history-landed）、poison-reset。

### ChatViewModel.kt
- Started 调 window.onReentered()；内容映射 shown+空+openError 落 Error 不再
  永久 Loading。

### ChatScreen.kt
- 中央圈 16s 过期终局：转可重试错误态（Retry 走 window.retry 自愈重开），
  圈永不常驻。玻璃/底栏未动。

### HistoryLoads.kt（core/data）
- fetch 总预算 20s：超时取消 fetch、释放历史串行锁、记 load-timeout，
  调用方静默重试接手；自愈从分钟级压到秒级。
- loads 条目 invokeOnCompletion 清理，含启动前被取消的 lazy load。
- 本地开窗读取代其他 load（第一帧优先，onlyLocal 不排服务器 fetch 后面）。
- 话题本地深读：本地库逐页往旧读过滤话题消息到一屏（最多 10 页、游标
  不动/空页终止），有本地历史先渲染，服务器仍不问第一帧。

## 回退点
- ChatWindow：newer 静默重试段删恢复 shownError 内联错误；总预算改回各
  OPEN_TIMEOUT；healEmptyWindow/onReentered 调用删恢复旧行为；分页 finally 删。
- ChatViewModel/ChatScreen：onReentered 调用、openError 映射、中央圈过期删。
- HistoryLoads：fetch 预算删、Local 取代条件收回、filledTopicLocally 调用删。
各项独立可回退。

## 真机验收
1. 反复进出话题/群聊 20 次（含未读、快速进出）：无空白、无中央圈、无重影。
2. 触发一次后不杀进程反复进出话题/群聊：自动恢复，不挂圈不挂错误条。
3. 断网/代理切换后进任意频道：先见本地历史、无整页无连接错误；恢复网络
   自动补齐，不用手动重试。
4. 讨论版底部不再出现「无法加载更新的消息」；断网时静默重试，恢复自动补齐；
   主动拖到底持续失败最多一个小胶囊。
5. 导出日志含 newer-fail/topic-empty/poison-reset/load-timeout 行可归因恢复耗时。
6. 7.3 转圈守卫、7.5 吐司守卫、7.6 转场、7.7 锚点、评论三态、角标不回归。

## 编译风险 / 未验证
未编译。自查：4 文件重复 import 无、括号平衡全过、无新增冗余判空、新增行
≤120 列（超长均为既有行）。
风险：coroutineContext[Job] 在 launch 接收者内可用性（照 HistoryLoads 现有
用法）；onReentered 与 VM init open 的时序（openedOnce 守卫）；history-landed
渲染锚点 Newest 与未读分隔（仅开窗结束/错误后触发）；fetch 20s 预算对慢代理
大页的误杀（静默重试兜底）；话题本地深读 10 页本地读耗时；detekt 格式。
未验证：全部真机项待验；毒化确切触发实例未经日志实锤，锁/标志/条目/空窗
四条路径均已封死并埋点，再现可由日志归因。
