# Stage 5.9 — 发送按钮方框包圆 + 代理外部评审 6 条

## 发送按钮方框包圆（用户截图）

根因：双层玻璃叠加。发送按钮 modifier 上画 18dp 圆角方形
`chatGlass`，内层 GlassMaterial 包装层又自带 42dp 圆形玻璃
（`iconButtonImpl` 忽略 shapes 参数、恒画 CircleShape），方形套圆形。
语音按钮同病（胶囊玻璃套圆形玻璃），保存编辑按钮是圆形套圆形双轮廓。

修复：发送/保存/录音全部改单层 `GlassIconButton` 本体即按钮，
容器与玻璃同形（发送/保存 CircleShape，录音 RoundedCornerShape(50)
静止为圆、录音变宽为胶囊），无第二层轮廓。`composerActionShapes`
按下形改回圆形，语音↔发送 morph 全程圆形。表情/附件圆钮本就是
单层 ChatGlassIconButton（CircleShape），无此问题。顺查 FAB：
GlassMaterialFab 单层且 shape 透传，无方形包圆；全仓已无
mediumSquareShape。

## 代理外部评审 6 条（逐条核实，全部属实并已修）

1. **全局/自定义字段名**：核心以 Go json.Marshal 序列化 sing-tun
   tun.Options，键名可能是 snake_case 也可能是 PascalCase
   （AutoRoute/IncludePackage），ProxyVpnService 只读 snake_case，
   字段不匹配时 auto_route 与应用筛选被静默忽略。修：所有 tun
   字段双拼写读取（optAnyArray/Boolean/Int）。
2. **自定义空列表**：一个应用不选时 include_package 为空数组，
   Android 读作捕获全部。修：引擎连接前拦截，自定义模式空选
   直接失败并提示先勾选应用。
3. **VPN 被收回直连泄漏**：原 handleRevoked 关闭 TDLib 代理，
   Telegram 静默直连暴露真实 IP。修：保持 TDLib 指向已停的本地
   SOCKS 入站（阻断而非泄漏），状态 FAILED 明示，用户手动重连
   或断开才解除；saved connected 保留。
4. **连接失败未清理**：cleanupAfterFailure 只停核心/VPN，不清
   TDLib 代理，半设条目让 Telegram 卡连接中。修：失败清理补
   disableTdlib（与第 3 条区分：用户主动连接失败清理，被收回阻断）。
5. **Clash 订阅连不上**：parseClashYaml 只读 name/type/server/port，
   outboundJson 为空，除 SOCKS5 外全连不上。修：完整转换
   vless/vmess/trojan/ss/hysteria2/socks5，含 tls/reality/utls/alpn、
   ws/grpc/h2 传输、hy2 obfs/带宽；支持块式嵌套（ws-opts 等）
   与一行 flow 式条目。
6. **本地 SOCKS 无密码**：127.0.0.1:20808 任何应用可借用。修：
   每次连接生成随机用户名/密码写入 socks inbound users，TDLib
   带凭据连接。

## 验收

- 输入框有字：发送按钮单层圆形玻璃，与语音按钮 morph 全程圆形，
  按下不变方；表情/附件圆钮单层。
- 全局模式 TUN 有路由、自定义只代理勾选应用；自定义空选点连接
  被拦截提示；连接中开其他 VPN 抢占后 Telegram 阻断不直连、
  代理页明示；连接失败后 Telegram 不卡连接中；Clash 订阅节点
  可连；其他应用无凭据连不上 20808。
