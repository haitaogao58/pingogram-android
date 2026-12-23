# Stage 7.3 — 外部反馈四条 + 转圈残留/冷启动 + 评论三态 + 角标乐观清零

未编译（本地无 SDK，靠 CI + 真机）。自查：41 个改动文件（37 .kt + 4 strings.xml）重复 import 无、括号平衡全过、无新增冗余判空（子任务各自核 + 协调者全量复核）。

## A1 通用设置找不到
- 根因：全仓「通用」零命中，设置只有本机/个性化/提醒与隐私/应用四组，语言/通知/自动下载/对话分散，无通用入口、搜索也搜不到。
- 改动：设置首页靠前新增液态玻璃「通用设置」行（复用 canonicalGlass 行组件）；新增通用页直达已有子页（对话/通知/数据与存储/语言/外观/省电），机器人组内放 Mini Apps 开关；新路由+搜索可达、双栏可用。
- 回退：删入口行+通用页两文件+路由/枚举/导航+字符串。
- 验收：首页见入口、搜「通用」可达、逐行直达原页返回回通用页。

## A2 机器人 Mini App 打不开
- 根因：链路完整（菜单/inline/键盘/t.me → opener → check → route → WebView，TDLib openWebApp/getWebAppUrl/getMainWebApp 在），但 Mini Apps 默认关闭且开关藏深处，点按钮只弹已关闭；另 4 处找不到机器人静默 return。
- 改动：默认改开启（显式关过保持关，首次逐个机器人仍确认）；4 处静默改弹「Mini App 无法在此打开」；开关进通用页。
- 回退：DataStore 缺省一行改回 false；提示四处单独回退。
- 验收：菜单/inline/键盘/t.me 链接均打开；手动关后弹已关闭带设置动作。

## A3/A4 文件夹：长按加入 + 添加不进去
- 根因：TDLib 参数没错。①编辑器 picker 只订阅主列表第一页 50 个，归档/靠后频道选不到；②保存后新加入 chat 在文件夹列表 position 缺失、列表记 isComplete 永不再加载，看不见。
- 改动：长按多选工具栏新增「加入文件夹」→ 液态玻璃 sheet 列全部文件夹+勾选（以 Chat.lists 为准含类型规则），点选加入/再点取消、多选支持；新旧入口共用 setChatsInFolder（同一 editFolder 实现，取消进 excluded 防类型规则拉回，删空弹错）；编辑保存后主动分页 loadChats 该文件夹拿 position；picker 改 Main+Archive 合并全量分页；folders 变化失效 isComplete 并刷新当前文件夹。
- 回退：删 AddToFolderSheet + 定点回退 setChatsInFolder/loadFolderChats/picker 合并/VM 失效逻辑。
- 验收：长按加入后切 tab 立即可见、取消消失；编辑器能搜归档/靠后频道；翻到底再加仍可见；多选、删空弹错、无文件夹引导文案。

## B 转圈残留 + 冷启动 + 有内容绝不中央圈（硬规则）
- 根因1（双红圈乒乓）：短群同时 near 两端，older/newer 同触发，urgent 取代让 older 静默 Success 无页，loadOlder 当真页递归再载，newer 再取代——两圈永不熄；且分页/jump/catch-up/sync 无超时。
- 根因2（冷启动转半天）：本地读 2s 上限被放弃掉进 cold 服务器路径还排历史锁；冷启动 DB 未开 plain request 被拒（本地读答无历史、getChat 失败把历史换回 Loading）；Local load 豁免 urgent 取代排队；opening 只查一次窗口；requestWhenReady 等待无上限。
- 改动：分页只有边缘真移动才链下一页、无进展停+日志；分页 12s/跳转 10s/catch-up 12s/sync 10s 超时终局；到尾端圈不显示；分页圈 24dp 小指示 600ms 延迟 + UI 15s 自动撤。冷启动：provisional watcher 历史任何路径进窗口立即渲染（30s 有界）、本地读等待上限 10s 不放弃；HistoryPages/getChat 改 requestWhenReady（等 DB 打开不等网络）；urgent 取代含 Local；ready 等待 30s 有界终局。
- 硬守卫：ChatRoute 本 composition 渲染过 Content 后 Loading 永不替换它（保留 lastContent），中央圈只剩从未显示过消息一种情况（900ms 延迟+10s 错误/重试）。同步无 UI；媒体/发送圈气泡内局部；sheets 圈不盖列表。
- 回退：watcher/select 恢复 2s 单查；requestWhenReady 逐处改回；lastContent 守卫/15s 撤独立删；进展守卫删恢复旧递归。
- 验收：①杀后台冷开进活跃群本地历史秒显、无大圈、新消息后台补齐；②消息显后任何操作中央圈永不出现永不盖消息，分页只有边缘小圈 ≤15s 撤；③真无本地历史短暂无圈→900ms 小圈→消息或错误+重试 10s 终局；④断网冷开本地历史照常、恢复后补齐。FCM 唤醒不在本版（7.4 再议）。

## C 评论「评论 3」却未开启
- 根因：参数没错，状态映射错——thread/loadNewest 任一失败写 Unavailable 并弹吐司；replyCount==null 直接判未开启误杀群 0 回复；被取代 loadNewest 空历史误报抢首评。
- 改动：新增 Failed 状态+RetryComments；三态严格（未开启=无计数且 TDLib 无 thread；抢首评=thread 存在确知 0 条；失败=其余含已知计数时 NotFound/15s 超时/空页重试仍空）；不以 replyCount==null 拦截；有计数优先加载、标题按 thread 回写；失败只抽屉内呈现不弹吐司；输入框仅 Empty/Loaded 显示。
- 回退：删 Failed 分支恢复 Unavailable 映射。
- 验收：频道 3 条正常展示、关评论显未开启、群 0 回复显抢首评可发、断网显失败+重试无吐司。

## 追加 下跳角标延迟消失
- 根因：角标直读 chat.unreadCount 等服务器回执链；thread unread 是打开时快照永不刷新。
- 改动：VM 记录 seenUpToId 进 mapper 乐观计算：看到最新且到尾立即 0、窗口覆盖已读点按实数、有缺口服务器计数减已看数；回执只校准。已读上报链不变。
- 回退：删 seenUpToId 透传改回直读。
- 验收：滚到底角标（含@）立刻消失、讨论群新消息角标涨看到即清、退出列表角标与服务器一致。

## 编译风险 / 未验证
- 未编译。风险：select watcher.onJoin 签名、ChatRoute/ChatStates 新 import、SettingsPage 穷举、ChatListViewModel AssistedInject 新参数、ChatRowAction 新枚举 when、sealed Failed 穷举、DelayedLoadingIndicator 参数名、detekt 格式、单测断言旧默认。
- 残留：聊天列表首帧仍等 DB+首批 update（无磁盘快照）；requestWhenReady 影响既有调用方超 30s 变 Error+重试（预期终局）；viewMessages 失败不重试既有语义保留。
