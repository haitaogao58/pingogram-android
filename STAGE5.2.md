# Stage 5.2 — 代理大改：修连接、连接按钮、延迟排序、三模式、日志

用户真机反馈（5.1 包）：「要有明确的连接按钮，并且自动按照延迟排序，然后
可以选择仅代理本应用，或者全局，亦或者是添加自己想要的软件包名或者名字，
可以看见应用图标，获取应用列表。现在的问题是无法连接代理，可以测试速度」
追加：「再加上个日志功能，和导出日志，这样可以方便排查问题所在」。

## 无法连接的根因（测速通、连接不通）

测速是直连 TCP 探节点端口，不经过核心；连接要走核心 DNS 解析节点域名。
三处断链：

1. **核心本地 DNS 回调挂死**：`libcore/dns_box.go` 的
   `ExchangeContext.Success()` 没调用 `c.done()`（`RawSuccess`/`ErrorCode`
   都调了）。Kotlin 侧 lookup 解析成功回调 success 后，Go 侧在 `<-done`
   上等到 DNS 查询超时——节点域名解析永远失败，连接挂死。已补 `c.done()`
   并注释偏离上游原因。
2. **平台接口全是桩 + 没 setAsMain**：5.0 的 `BoxPlatformInterface` 回调
   全返回假值（openTun 抛异常、autoDetectInterfaceControl 返回 null、
   uid/package 假值），且从未调用 `BoxInstance.setAsMain()`，protect
   server 没起，核心出站 fd 无从 protect（TUN 模式必回环）。另
   `initCore` 传了 `logEnable=false`，核心日志被关，失败无从排查。
3. **TDLib 代理不复用、错误无阶段**：每次连接 `addProxy` 新增一条；
   失败只显示异常 message，不知道死在哪一步。

## 已落地

- **引擎层** `ui/proxy/ProxyEngine.kt`（@Singleton）：连接状态机
  （未连接/连接中/已连接/失败+带阶段前缀的中文原因），分阶段记日志
  （模式/协议/节点名，不记 server 与凭据）；TDLib 代理先查已有条目复用
  enable、凭据变了 edit 更新；失败停核停 VPN 不留半截状态。
- **核心桥** `SingBoxCore.kt` 重写：logEnable=true（1MB 核心日志）、
  平台接口真实现（protect/openTun/uid/package/连接 owner）、启动后
  setAsMain、轮询本地 SOCKS 入站确认监听才报成功。
- **三模式**：
  - 仅本应用：本地 SOCKS 入站 + TDLib 代理（5.0 路径，修好 DNS 后可用）。
  - 全局：VpnService TUN（`ProxyVpnService`，系统 VPN 授权弹窗、
    前台服务通知），所有应用走节点；本应用排除出 TUN、仍经 SOCKS 走
    节点，核心自身 socket 不回环。
  - 自定义应用：应用选择器（图标+名字+包名、搜索、多选，本应用置顶
    标注「Telegram 流量」），选中应用进 TUN include 列表；勾了本应用
    则 Telegram 经 SOCKS 走节点，没勾则 Telegram 直连。
  - SOCKS5/MTProto 节点：仅本应用模式直走 TDLib；全局/自定义下 socks
    构造成核心 outbound，mtproto 明确报错不支持。
  - 配置生成 `SubscriptionParser.buildConfig(node, port, mode, apps,
    ownPackage)`：TUN 入站（gvisor、auto/strict route）、DNS 分流
    （节点域名走平台本地解析，应用 DNS 劫持后经节点远程解析防泄漏/
    防挂）、私网直连规则。
- **连接按钮与排序**：整宽玻璃大按钮（连接/连接中点击取消/已连接·
  节点·延迟点击断开/失败显错误点击重试）；点节点只选中，已连接时点
  新节点或切模式自动重连，自定义列表改动下次连接生效；一键测速
  （8 并发，导入后自动测一轮），测完按延迟升序、未测居中、超时沉底
  （Hysteria2 为 UDP 直接判超时并注明属正常），延迟持久化。
- **持久化恢复**：模式/自定义应用/选中节点/连接开关/延迟加密存档；
  进程启动（Application 后台段）若上次留着连接则自动恢复；VPN 权限
  被收回时不弹窗，代理页显示失败原因待手动重连。
- **日志** `ProxyLog.kt` + `ProxyLogScreen.kt`：应用连接事件与核心
  neko.log 合并实时滚动（每秒轮询增量、跟随开关）、清空；导出分享
  txt / 存为文件，导出前脱敏：订阅 URL 与 token、节点密码/uuid/
  secret、api_hash 类键值、长 hex 一律打码。日志入口在节点列表上方。
- **权限**：新增 `QUERY_ALL_PACKAGES`（应用列表）与
  `FOREGROUND_SERVICE_SPECIAL_USE`（VPN 前台服务），manifest 带用途
  注释。注意 QUERY_ALL_PACKAGES 是 Play 敏感权限，自用/侧载无碍，
  若将来上架需申报或改 `<queries>` 方案。
- 全组件 canonicalGlass（连接按钮/分段/节点行/应用行/复选圆/日志面），
  零描边零假高光。

## 验收

1. 仅本应用：选 VLESS/Hy2 节点点连接，状态已连接，Telegram 收发正常；
   断开恢复直连。失败时按钮下方与日志能看到死在哪一步。
2. 测速后列表自动按延迟排序，超时沉底；重启后排序与选中保留。
3. 全局：首次弹系统 VPN 授权，同意后其他应用（如浏览器查 IP）走
   节点，Telegram 正常；断开后 VPN 图标消失、全部直连。
4. 自定义：勾选某个应用后仅它（和勾选时的本应用）走节点，未勾选
   应用直连；搜索能按名字/包名过滤，图标正常。
5. 杀进程重开：上次连接自动恢复（模式/节点一致）。
6. 日志：连接过程事件+核心日志实时滚动；导出 txt 里无订阅 token、
   节点密码/uuid。
7. 全组件液态玻璃折射壁纸，无描边无白卡。

## 风险

- 本地无 Java/Go 未编译，靠 CI 首跑（反射方法名、Compose API、权限
  清单断言若有需同步）。
- gomobile 平台回调方法名大小写（UID/WIFI 缩写）已按小写分发防御，
  未知回调记日志。
- 后台进程恢复全局/自定义可能撞 Android 12+ 前台服务启动限制，
  已捕获为失败提示打开应用重试。
- 应用图标主线程逐行解码（48dp 缓存），快速滑动首屏或轻微掉帧。
- 延迟/选中按节点名作 key，订阅重名节点共用（既有约束）。
