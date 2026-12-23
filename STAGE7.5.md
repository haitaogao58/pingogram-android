# Stage 7.5 — 错误吐司守卫 + thread-open 400 根治 + 内置代理不自启

本地无 Java/Android SDK：未编译、未真机验证，靠 CI + 真机验收。只改本地源码，未推送。

特皮 2026-12-23 19:21 两录屏：讨论群消息/typing/新消息正常，底部持续挂大胶囊
「出现错误。请重试。」数秒遮挡输入框上方。导出日志实锤：19:04 多次
`[error] toast source=thread-open type=Unknown code=400 suppressed=true`，
19:04:25 与 19:04:29 两次 suppressed=false 弹出，正是录屏时刻。

## 漏网根因

1. 主因：讨论群 thread-open 持续 400。判定错误：`replyCount != null && >0`
   被当「有讨论串可打开」，但讨论群内部消息（转发帖副本/被回复评论）
   `can_get_message_thread=false`，回复本就在当前会话，`getMessageThread`
   注定 400。本应用从未映射该字段。6.9 只有 30 秒去重，冷却过期必然再弹。
2. 结构漏口：`ChatEffect.ShowError` 默认 source="user-action"，未标记路径
   全被当用户动作放行；十余个子宿主/全局壳直达同一 Snackbar host，
   绕过去重与日志。
3. 次级漏网：整聊自动翻译、恢复的翻译/摘要自动重请求、搜索自动查询、
   媒体分页/预取/可见下载、catch-up 后自动已读——曾走吐司通道。
4. 形态：全局吐司渲染 Material Snackbar（最小高 48dp、宽上限 420dp、
   无底部间距），带 action 未写时长默认 Indefinite，可无限期挂着。

发出点枚举要点：文案只来自 DomainError.Unknown（debug 包 isDebuggable=false，
故无详情）；分页/catch-up/sync/自动下载/贴纸头像/已读/typing/置顶评论计数/
保活 WorkManager 原已静默；requestWhenReady 超时文案不同，可排除。

## 改动

### 1. 中心守卫（fail-closed 白名单）
新建 `core/common/ErrorToastGuard.kt`：只有 `user:` 前缀来源（用户刚做明确
动作）可弹；其它任何来源含新增未分类与 effect 默认值 `unclassified` 一律
静默。Silent 永不弹；同 user 来源+类型+code 30 秒冷却。effect 默认值翻转
为 unclassified，聊天内约 50 处用户动作逐个打 `user:*` 标；翻译/摘要
「刚点才弹」，恢复重请求静默；搜索初始查询静默（内联状态保留）。
宿主接守卫：ChatRoute、十余子宿主、媒体、chats、app 链接、联系人同步、
MiniApp 拒绝。settings/profile 等纯用户动作页未逐个接（不在讨论群覆盖面）。
静默计数 key=source|type|code（上限 128），日志节流第 1/每第 10 次写
OpenChatLog，代理日志导出新增「静默错误计数」段；只记 source/type/code/count，
无内容/ids/密钥，Unknown message 永不记录。

### 2. thread-open 永不弹 + 400 根治
- `ChatThread.open()`/`PinnedNames.openThread()` 不发 ShowError，失败只计数。
- `ThreadRequestGate`：同 id in-flight 去重；确定性失败（含 400）本 VM
  生命周期停重试；瞬时失败退避 30 秒翻倍、5 分钟上限；失败降级
  `ThreadState.Degraded` 整聊正常显示，不进错误页。
- 根因侧：群内不再出「N 条回复」按钮（只给频道帖）；仓库先查
  `GetMessageProperties.canGetMessageThread`，false 直接降级 NotFound
  不发请求（护住媒体评论/置顶/讨论串三调用方，7.3 评论三态不回归）。
  domain MessageProperties 新增 canGetMessageThread + 映射 + demo 赋值。
  代价：群内无独立回复串视图（此前即 400 从未可用）。

### 3. 吐司小胶囊
`GlassMaterialSnackbarHost` 自定义紧凑胶囊：高 36dp、宽上限 320dp、
文字单行省略、底部 8dp 间距不贴输入框；canonicalGlass 薄 tint 真折射
零描边不变。时长 host 统一上限：无动作 2 秒、带动作 5 秒（无视
Short/Long/Indefinite）；同文案同动作 2.5 秒内重复直接 dismiss 不排队。
副作用：链接解析超 5 秒「取消」先消失（解析继续）；撤销类 10 秒变 5 秒；
debug 错误详情单行省略。跨 host 去重未做。

### 4. 内置代理不自启 + 残留摘除（特皮：我没有点连接呀）
根因：5.2 自动恢复——Application 启动只要存档 connected=true 就按上次
模式（全局）自启 sing-box 核心+VPN+挂 TDLib socks，与外部 NekoBox 抢
VPN；保活拉起进程等同触发。另 ProxyVpnService START_STICKY 可被系统复活。
- 自动恢复改明确开关「启动时自动恢复连接」默认关（旧存档读为关）；
  关时启动不启核心、不建 VPN、不挂代理，只清标记摘残留。现存
  connected=true 下次启动被清且不再自启。
- ProxyVpnService 改 START_NOT_STICKY；无引擎回调启动立即停、不占 VPN 槽。
- 残留四路径修复：连接先写新凭据入 TDLib 条目再启核心（治认证失败窗口）；
  断开/失败/被收回/自定义未勾本应用统一 disable+removeProxy 摘除本地
  127.0.0.1:20808 条目（手加代理永不触碰）；被外部 VPN 收回反转旧
  「留残留防泄漏」为停核心+摘条目+清标记，Telegram 走直连/外部 VPN
  （代价：无外部 VPN 时被收回将直连，需手动重连）；恢复失败清标记摘条目。

## 改动文件
89 个源码文件 + 本文档。清单按模块：app 9（AppLinks/ProxyScreen/
PingogramApplication/AndroidManifest/proxy 五件）、core/common 1（新
ErrorToastGuard）、core/data 2、core/demo 1、core/domain 1、core/ui 7
（含 GlassMaterial2 与两 strings）、feature/chat 55、feature/chats 10、
feature/media 4。完整清单见协调者报告（mtime 全量核对）。

## 回退点
- 守卫：ErrorToastGuard.mayShow 改恒 true 即恢复旧行为（打标保留无害）。
- thread：恢复群内回复按钮与无预检请求；Degraded 分支保留无害。
- 吐司：GlassMaterial2 恢复 Material Snackbar 渲染与原时长。
- 代理自启：autoRestore 默认改回 true 恢复旧恢复逻辑；摘除逻辑独立可回退。
各项独立可回退。

## 真机验收
1. 讨论群停留数分钟：不弹胶囊；群内无「N 条回复」按钮；频道评论照常开。
2. 导出日志含 toast silent source=thread-open 计数段（或已无 400）。
3. 发送/转发/删除失败仍弹小胶囊，2 秒消失不挡输入框，30 秒不重复。
4. 杀进程重开（自动恢复关）：核心不跑、NekoBox 不被抢、Telegram 经外部
   代理正常、无新增认证失败；代理页开关默认关。
5. 手动连接全局再断开：TDLib 代理列表无 127.0.0.1:20808 条目；
   连接中开 NekoBox 抢 VPN：内置停用且 Telegram 不断。
6. 转发「打开」5 秒消失；7.3 转圈/评论三态/角标、7.4 横滑/保活/通知不回归。

## 编译风险 / 未验证
未编译。自查：89 文件重复 import 无、XML 解析通过、各子任务括号/冗余判空
已查。风险：ErrorToastGuard summary 解构、ThreadRequestGate shl、
ChatWindow when else 覆盖、SnackbarHostState API 与 detekt 风格、
canGetMessageThread 字段名（1.8.70 文档确认）、removeLocalTdlibEntry
return@forEach、代理页开关 Row weight。settings/profile 等页未接守卫为
已知范围外。全部真机项待验。
