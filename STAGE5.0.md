# Stage 5.0 — 代理实现：搬入 NekoBox 的 sing-box 核心

用户授权整套搬 NekoBox（「你可以把它搬过来」），代理页从占位改真功能：
订阅导入 → 节点列表 → 选节点 → sing-box 本地 SOCKS 入站 → TDLib 代理指向
本地。所有新组件 canonicalGlass 底栏同款（输入、按钮、节点行、徽标、直连
胶囊），零描边、零假高光、无 Material 卡片。

## 调研结论

### 订阅格式（用户提供的真实订阅，本机临时拉取，未记录 URL/token/节点凭据）

同一订阅按 UA 返回三种格式（面板 UA 协商，NekoBox 同款机制）：

| UA | 格式 | 节点 |
|---|---|---|
| sing-box | 完整 sing-box JSON 配置（dns/inbounds/outbounds/route） | outbounds 内含全部节点 |
| clash.meta | Clash YAML（proxies/proxy-groups） | 同下 |
| 默认 / v2rayNG | base64 URI 列表 | 45 节点：VLESS 29、Hysteria2 16 |

无 SOCKS5/MTProto 节点，全部需要本地核心。拉取策略：先以 sing-box UA
请求，outbounds 直接解析为节点（免 URI 转换）；不行再 clash、再 base64。
URI 列表另支持 vless/trojan/hysteria2/vmess/ss/socks 的本地转 outbound，
Clash YAML 目前只解析名称/类型/服务器/端口（转换待后续，sing-box UA
可达的面板不走这条）。

### 选型：NekoBox libcore vs 官方 libbox vs TDLib 自带

- **NekoBox（MatsuriDayo/NekoBoxForAndroid，GPL-3.0）**：`libcore/` 是 Go
  模块，gomobile 封装 MatsuriDayo 的 sing-box fork + libneko，bind 成
  `libcore.aar` 放 `app/libs/`，Kotlin 调 `libcore.Libcore`
  （`initCore` / `newSingBoxInstance(config, LocalDNSTransport)` /
  `BoxInstance.start/close`）。核心源码不进仓：构建时 clone sing-box 与
  libneko 两个兄弟仓并 checkout 固定 commit，go.mod replace 指过去；
  gomobile 用 MatsuriDayo fork（gomobile-matsuri，master2 分支）；bind
  tags `with_conntrack,with_gvisor,with_quic,with_wireguard,with_utls,
  with_clash_api`。其整包 arm64 APK 14.5 MB（1.4.2），即核心 .so 压缩后
  约 10 MB 量级。本项目同为 GPL-3.0，许可证兼容，搬入保留 LICENSE 与
  出处注释。
- **官方 libbox（SagerNet/sing-box）**：`make lib_android` 同样 gomobile
  bind，官方 SFA arm64 APK 35.5 MB（功能/tags 更多）；PlatformInterface
  需实现 TUN 等一整套。体积与适配面都比 NekoBox 路线大，且用户指定参照
  NekoBox，未选。
- **TDLib 自带 SOCKS5/HTTP/MTProto**：已有完整入口（设置→数据与存储→
  代理，ProxyRepository）。本阶段复用它做最后一公里：sing-box 开本地
  SOCKS 入站 127.0.0.1:20808，TDLib 代理指向它；订阅里的 SOCKS5/MTProto
  节点则跳过核心直连 TDLib。不用 VpnService/TUN，只代理本应用流量，
  不抢系统 VPN（NekoBox 的本地 SOCKS 模式同理）。

### 体积与 CI

- 现 debug APK 约 75 MB（arm64）。libcore 只 bind arm64（NekoBox bind
  四 ABI），预计 APK 增加约 10–15 MB；确切数字以 CI 产物为准，超预期
  再砍 tags（如 wireguard/clash_api 本场景用不上）。
- CI（.github/workflows/ci.yml debug-apk job）：新增 libcore AAR 缓存
  （key = libcore/** + tools/build-libcore.sh 的 hash）、setup-go 1.24.x
  （原 `^1.25` 解析到 go1.27.5，gomobile-matsuri go.mod 的
  `godebug gotypesalias=0` 在 Go 1.27 被移除导致 bind 加载 go.mod 失败，
  run 50976873805；gomobile 要求 go 1.24.0、libcore 为 go 1.23.1，
  故钉 1.24.x，不动 vendored 代码）、
  `tools/build-libcore.sh`（clone 固定 commit 的 sing-box/libneko 兄弟仓
  → 装 gomobile-matsuri → bind arm64 → app/libs/libcore.aar）。缓存命中
  跳过 Go 构建。首跑需下载 Go 依赖与编译核心，预计多几分钟，45 分钟
  timeout 内；后续命中缓存近零成本。
- AAR 是构建产物不进仓（.gitignore 已有 *.aar）。Kotlin 侧经反射桥
  `SingBoxCore` 调 `libcore.Libcore`，无 AAR 的构建照常编译运行，代理页
  显示「核心未包含在此构建」；有 AAR 时真启动。平台接口（NB4AInterface/
  BoxPlatformInterface/LocalDNSTransport）用动态代理实现 SOCKS 模式所需
  的最小面：openTun 不用、本地 DNS 走系统解析。

## 已落地

- `libcore/`：NekoBox libcore Go 源码整套 vendored（含 LICENSE，GPL-3.0）。
- `tools/build-libcore.sh`：上述构建脚本（出处注释在文件头）。
- `app/libs/*.aar` 依赖接入（fileTree，缺失不报错）。
- 代理页真功能（`ui/ProxyScreen.kt` + `ui/proxy/`）：
  - 订阅链接输入（玻璃输入框）、导入、清除；URL 与节点凭据经
    AndroidKeyStore AES-GCM 加密存私有 SharedPreferences，不进日志
    （ProxyNode.toString 脱敏）。
  - 节点列表：名称、协议徽标、选中态玻璃高亮、TCP 测速徽标
    （UDP-only 的 Hysteria2 会显示超时，属预期）。
  - 选节点：sing-box 配置生成（本地 SOCKS 入站 + 节点 outbound +
    direct + 本地 DNS）→ 核心启动 → TDLib 代理指向 127.0.0.1:20808；
    SOCKS5/MTProto 节点直走 TDLib；「直连」停核心并禁用 TDLib 代理。
  - 核心状态徽标与 sing-box 版本显示。
- 未做：开机/进程重启后自动恢复代理（核心随进程死，TDLib 仍指本地
  SOCKS 会连不上，需进代理页重点节点或直连——下一阶段做持久化恢复）、
  Clash YAML 节点转 outbound、URLTest 真测速（libcore 有 urlTest，
  下一阶段接）、流量统计。

## 验收

1. CI 绿且 APK 体积增量在预期内（记录实际数字）。
2. 代理页粘贴订阅导入，节点数与协议分布正确；杀进程重进节点还在
   （加密存储恢复）。
3. 点 VLESS 节点：状态「sing-box 已启动」，Telegram 能连通收发；
   点 Hysteria2 节点同理；点直连恢复直连。
4. 测速徽标出数字（Hysteria2 超时为预期）。
5. 全组件液态玻璃：输入/按钮/节点行/徽标折射壁纸，无描边无白卡。
