# Stage 9.1 — 官方架构对照互补：拆串行锁与渲染门，话题官方请求竞速

本地无 Java/Android SDK：未编译、未真机验证，靠 CI + 真机验收。只改本地源码，未推送。

特皮 2026-12-25 15:31 指令（原话：实在不行你把官方的那一套搬过来；对照一下，
进行互补）：不是全盘推翻，官方稳的机制搬过来，咱们已验证好用的（本地先渲染、
live 秒刷、引用本地瞬移、错误静默）保留，冲突处以官方为准。不抄官方源码逐行，
只对齐架构。

## 官方对照表

| 机制 | 官方做法 | 本仓现状（9.0） | 取舍 | 理由 |
|---|---|---|---|---|
| 打开对话首帧 | 先读本地库历史渲染，服务器同步后台合并 | 内存→本地库→provisional 渲染→后台 fill（6.8） | 保留本仓 | 已验证秒开，与官方同向 |
| 列表渲染驱动 | 消息数组有什么显示什么，TDLib 更新流驱动 | history 有消息但 `shown==null` 时整页 Loading/Error（渲染门） | **搬官方**：拆渲染门，有消息即 Content，锚点后到再校正 | 渲染门是自创状态机，毒化时整页圈/错误盖住已有消息 |
| 请求并发 | TDLib 请求互相独立，本地读不排网络请求后 | 每 history 一把串行 Mutex，fetch 全程持锁，挂死毒化一分钟并扩散（9.0 根因） | **搬官方**：删串行锁，请求并发，合并时排序守卫 | 锁是毒化来源；官方无此锁 |
| 分页单飞 | 每方向至多一个在飞请求，失败即释放可重试 | LoadKey 单飞共享 + 锁排队 + supersede 取消 | 保留单飞，删排队；supersede 只剩 replacing 意图（跳最新/跳消息） | newer 不再需要取消 older 才能通过；local 与 fill 竞速靠合并序号守卫 |
| 页合并顺序 | 按消息 id 合并，旧请求晚到不覆盖新位置 | 持锁串行合并，loadId 单占 | **搬官方思路**：落地顺序合并 + generation 守卫（replacing 后旧分页页丢弃）+ replacing 序号守卫（旧 replacing 页晚到丢弃） | 并发下防 gap、防旧页覆盖新意图 |
| 话题/讨论串历史 | 直接 `getForumTopicHistory`/`getMessageThreadHistory`，TDLib 本地能答先答、需服务器再问 | 只读整聊本地历史过滤话题（深读 10 页），官方请求只在后台 fill | **互补竞速**：官方请求与本地过滤同时跑，先到非空者渲染，败者取消；官方页顺带证明 reachedEnd | 官方路径一跳到位且 live 秒入；本地过滤断网兜底不等待网络 |
| 整聊本地读 | `getChatHistory(only_local=true)` 先行 | 同左（6.8） | 保留 | 已同官方 |
| 连接状态 | 只影响顶栏连接提示，不挡列表渲染 | 聊天页不读连接态；但 openError 可整页盖住（shown 门） | 保留不读连接态 + 拆渲染门后错误永不盖已有消息 | 与官方一致 |
| 整页错误态 | 无（最多提示/重试入口，列表照常） | 冷开无本地历史时整页错误+重试；有历史时靠守卫拦截 | 保留冷开终局（真无历史+失败），有消息永不整页错误 | 代理挂死需终局出口，官方靠连接提示；此为保留差异 |
| 开窗预算/超时 | 无总预算，TDLib 请求自带终局 | 开窗总预算 12s、fetch 预算 20s、分页 12s | 保留 | 慢代理下防指示器常驻；不再毒化他人，仅 bound 本请求 |
| live 新消息 | 更新流直接入列 | reachedEnd 才入列，否则 catch-up 分页补尾（7.2） | 保留 | 防 gap；话题官方页证明 reachedEnd 后更接近官方 |
| 引用跳转 | 定位消息并加载其上下文 | 本地瞬移先锚定高亮、exact 页后台补（7.8） | 保留 | 已验证比官方等待更快 |
| 错误呈现 | 静默/小提示，不盖列表 | newer 静默重试+小胶囊（9.0）；older 边缘内联重试 | 保留 | 与官方同向；older 是用户主动翻到顶的边缘重试，不盖消息 |
| 锚点隐藏 | 无（列表直接定位） | hideUntilAnchored alpha=0 + 1500ms 超时显形（7.7） | 保留 | 防锚点跳变闪烁，已有超时终局，非毒化源 |
| 空窗自愈/重进自愈 | 无 | healEmptyWindow、onReentered（9.0） | 保留 | 兜底安全网，正常路径不触发 |
| 转场/玻璃/气泡 | — | canonicalGlass、iOS 曲线转场 | 不动 | 铁标准 |

## 根因（本版针对）

9.0 已封死锁毒化的症状（预算、finally、poison-reset），但架构上仍是自创串行
状态机：每 history 一把 Mutex + shown 渲染门 + 话题只走本地过滤。任一 fetch
挂住仍占锁至预算过期，渲染仍等 shown 声明，话题首帧仍可能深读 10 页本地或
过滤为空落冷开。官方没有这三样，故本版对齐：请求并发、列表由历史驱动、
话题走官方请求（与本地兜底竞速）。

## 改动（5 个 .kt）

### core/data HistoryLoads.kt
- 删 `chatLocks` 串行 Mutex：load 不再排队，fetch 立即跑；单飞共享（LoadKey）
  与 around 最新意图守卫保留。
- supersede 收窄为 replacing 意图（Newest/Around）；Newer、Local 不再取消他人，
  竞速结果由合并守卫裁决。
- loadPage 捕获窗口 generation 传入 finishingLoad；fetch 20s 预算保留（bound
  指示器与静默重试，不再是解锁手段）。
- 话题开窗竞速：`localOpening` 话题分支同时跑官方历史请求
  （getForumTopicHistory/getMessageThreadHistory 等，10s bound）与本地过滤深读，
  先到非空者为首帧页并取消败者；官方页 reachedEnd=true，本地页维持未证明；
  日志 `topic-open-page source=official|local count=`。整聊分支不变。
  本地过滤逻辑抽为 `localMessages` 共用。

### core/data HistoryCache.kt
- HistoryWindow 新增 `activeLoads`（在飞 load 数，change log 生命周期）、
  `generation`（replacing 合并递增）、`lastReplacingLoadId`（已合并最新
  replacing 序号）。
- startingLoad 不再单占 loadId 清 change log：并发 load 共享 change log，
  最后一个 finishing 清理；applying 以 activeLoads>0 决定记录 change。
- finishingLoad 落地合并守卫：replacing 页序号 ≤ 已合并最新者丢弃；
  older/newer 页 generation 与当前不一致（已被 replacing 换窗）丢弃；
  其余按 id 越过当前边缘合并，change log 重放不变（Unload 跳过）。
- 窗口被淘汰重建/TDLib 重开后 activeLoads=0，旧 load 落地直接忽略
  （等效原 loadId 不匹配守卫）。

### feature/chat ChatViewModel.kt
- content() 拆渲染门：history 有消息即 Content（锚点 shown?.anchor，
  未到时 Newest 兜底、opening 落地后校正），shown==null 的 Loading/Error
  只在真无消息时出现。有消息永不被 Loading/Error 覆盖，不再只靠
  ChatRoute lastContent 守卫兜底（守卫保留作双保险）。

### 接口文档
- MessageRepository / TdlibMessageRepository KDoc 同步并发口径。

未动：canonicalGlass、悬浮底栏、气泡、搜索跳转、引用高亮、评论三态、
吐司守卫、保活、代理。ChatWindow 开窗/provisional/静默重试/live catch-up
逻辑未改（接口不变）。

## 回退点
- 串行锁：HistoryLoads 恢复 chatLocks.withLock 包 loadPage、supersede 名单
  恢复 Newer/Local；HistoryCache 守卫保留无害（串行下恒通过）。
- 渲染门：ChatViewModel.content() 恢复 shown==null 先行分支。
- 话题竞速：localOpening 话题分支改回只走 localMessages。
各项独立可回退。

## 真机验收
1. 冷启动（杀后台）进群/频道/话题：秒见本地历史，无中央圈，新消息后台补齐。
2. 断网/代理切换进频道与话题：先见本地历史，无整页无连接错误；恢复后自动补齐。
3. 反复进出话题/群聊 20 次（含快速进出、未读、短话题）：无圈、无空白、无重影；
   触发异常后不杀进程进出自动恢复。
4. 分页：上滑加载更旧、下滑/跳底加载更新，边缘小圈正常撤；上下同时翻不卡死、
   不丢页、不出现消息 gap 或重复。
5. 引用远跳转秒到高亮、搜索跳转、置顶跳转不回归；跳最新正常。
6. 话题内 live 新消息秒入列（官方页证明 reachedEnd）；讨论串评论三态不回归。
7. 导出日志含 topic-open-page source= 行与 open 耗时段，可归因首帧来源。

## 编译风险 / 未验证
未编译（本地无 SDK）。自查：5 文件重复 import 无、括号平衡全过、无新增
冗余判空、新增行 ≤120 列（HistoryLoads 一处 123 列为既有行）。
风险：select 条件子句与 Pair 类型推断（official/local 两 leg 同为
Pair<Boolean, Outcome<List<Message>>>）；coroutineScope 内 cancel 败者后
返回不等待其完成（coroutineScope 会等子协程结束——取消后本地深读在
requestWhenReady 挂起点响应取消，官方 leg 同理；若某 leg 忽略取消，
localOpening 会等它到 10s bound 为止，首帧渲染由 watcher/历史落地路径
先行，不被它挡住）；并发合并的 generation/序号守卫为新逻辑，真机需验
分页+跳转交错不丢页；官方话题页 reachedEnd=true 在本地库过期时可能
短暂放行 live 消息入列留 gap，后台 fill 随后校正；detekt 格式。
未验证：全部真机项待验；官方 leg 在真机上是否常胜本地 leg 待日志
topic-open-page 统计。
