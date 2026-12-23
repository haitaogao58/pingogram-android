# Stage 7.4 — 媒体左右滑动 + 保活升级 + 通知分离开关

未编译（本地无 SDK，靠 CI + 真机）。自查：25 个改动文件（21 .kt + 4 XML）重复 import 无、括号平衡全过、XML 解析合法、无新增冗余判空（子任务各自核 + 协调者全量复核）。

## A 媒体左右滑动
- 根因：抖音版只装 VerticalPager，无任何横向手势；原版 HorizontalPager 本有横滑。两版共用 PagerState/VM，故抖音版图片视频都只能上下滑。
- 改动（单文件 MediaViewerScreen.kt）：抖音版 pager 外层加横滑手势层，跟手横移（上限 0.75 屏宽、首末条 0.35 橡皮筋），松手驱动同一 PagerState animateScrollToPage(±1)，左滑下一条/右滑上一条、RTL 镜像；翻页/回弹走 iOS 曲线 token（push 320/pop 280）。阈值：拖 ≥ max(64dp, 0.14 屏宽) 或甩动 >700dp/s。仲裁：竖向占优或内层已消费即放弃归竖滑，横向 >1.5 倍竖向才认领；缩放时整层不装（横滑只平移、须缩回才切）；评论抽屉/···菜单打开锁双轴；落点在右侧按钮栏/底部进度条文案区/左上返回区不认领（须从画面中部起手）；捏合第二指/长按后拖/翻页动画中不认领。相册分段指示与计数走既有 settled 回写自动同步；原版 modifier 链原样无回归。
- 回退：删 douyinHorizontalSwipe 及 helper/常量/新增 import，抖音分支恢复 baseModifier，pagingEnabled 去掉 && !moreOpen；切原版即时绕开。
- 验收：视频/图片中部左右滑切条跟手、小拖回弹、甩动翻、首末橡皮筋；相册分段同步；缩放横滑只平移；进度条拖 seek/按钮/文案不误切；抽屉开不切；切原版再切回页与进度不丢；快速连滑不错页。

## B 保活升级（双进程取舍）
- 审计结论：拒绝 :sync 独立进程跑第二套 TDLib。Application 无进程判断，:sync 组件会在该进程重跑整套初始化（Hilt、TDLib client、通知引擎、代理）；TDLib 同一 databaseDirectory 双开必撞锁/打开失败，且有删库路径，竞态有损坏/误删消息库风险；设置 DataStore 无 multiProcess 双进程读写不安全。IPC 单写者要改全部 repository 层，超本阶段且风险最高。绝不做会损坏数据库的方案。
- 选定方案：单进程前台服务强化 + WorkManager 唤醒兜底。AOSP 划掉任务不杀已启动 FGS（stopWithTask=false），进程+TDLib 继续收消息落库、点开秒显；内存杀后 START_STICKY 拉起重建；onTaskRemoved 排 2 秒重启闹钟 + expedited 补同步；周期唤醒 15 分钟（有网、跨重启/更新保留）补同步发通知，延迟上限约一个周期。厂商（一加/ColorOS）划掉近强停时任何应用无法自活（微信靠厂商白名单），靠电池放行+自启动引导降被杀概率。已关用户有自检防复活，关/登出取消唤醒。
- 改动：KeepConnected 默认开启（DataStore 缺省 true，显式关保持关，备份键已在白名单无需迁移；domain KDoc 与设置页首帧默认同步改）；新建 KeepConnectedWork（周期+expedited 唤醒、@HiltWorker 持有 25s 等补同步）；Controller 排/取消唤醒；Service onTaskRemoved+自检；foss 清单加 REQUEST_IGNORE_BATTERY_OPTIMIZATIONS + stopWithTask=false（主清单未动）；新建 KeepAliveControls 契约控件（通知设置页保活组内、与保活开关同门控 foss 非 demo）：忽略电池优化一键系统对话框（已放行显示已放行）+ 自启动引导（ColorOS/小米/vivo/华为/三星组件逐级兜底应用详情）；保活通知文案低调中文「后台保持连接中 / 划掉后台也能及时收到新消息」；testFoss 四文件钉住单进程+新权限+唤醒断言。
- 回退：默认开一行改回 false；删 KeepConnectedWork + 控制器/服务相关接线；删 KeepAliveControls + C 侧调用 + 清单权限一行；文案/stopWithTask 单行回退。
- 验收（一加 13）：新装/清数据登录不进设置即有保活通知，手动关后重启仍关；划掉后台他人发消息即时通知、点开秒显，被厂商杀 ≤15 分钟补到；电池行未放行弹系统对话框、放行后变已放行；自启动行进 ColorOS 页或兜底；通知栏关闭后划掉不复活；重启手机自动恢复；登出服务与唤醒都停。

## C 通知分离开关
- 选择：频道默认关（完全不进通知栏）而非静音——特皮抱怨通知栏满，静音照样占满；应用内未读照常。实现为设备级 DataStore 偏好 + NotificationRenderer 过滤，不动 TDLib 账号级分类开关（避免污染其他设备、恢复丢原值）；只拦下永不放行已静音，例外/静音不回归。代价：本地频道关时例外取消静音的频道本机也不弹，页脚明说优先级。
- 改动：新增 DeviceNotificationPreferences（总开关默认开、频道默认关）+ 仓接口 + DataStore 实现（两键进备份白名单）；Renderer 偏好进每账号 combine（多账号共用、冷启动不先弹后撤），按 ChatType.notificationScope 过滤频道（含频道置顶 Mentions 组），总关全拦含锁定汇总，来电永放行；关时已存在通知逐条撤、再开静默重发不响铃。设置通知页顶部「本机通知」组两开关（canonicalGlass 行，频道行总关时变暗），保活组内集成 KeepAliveControls。保活服务与「连接」渠道不在此路径，不受影响。
- 回退：删 3 新文件+绑定+备份两键；Renderer 撤偏好过滤；设置页撤组与字段事件、6 条字符串。键残留无害。
- 验收：默认频道不进通知栏未读照涨、私聊/群正常；开频道静默出现、关立刻消失；关总开关全清但保活通知仍在、消息照到、来电仍响；多账号同管；群 @/静音/例外行为不变；冷开旧通知不复活、开关重启保持。
- 未覆盖（有意）：关键词提醒/每日摘要等显式提醒不受总开关管；若要通知栏只剩保活一条需再议。

## 编译风险 / 未验证
- 未编译。风险：媒体 changedToDown/Up 与 addPointerInputChange 扩展名、Density 接收者扩展、detekt 长函数；保活 androidAttribute("process") 缺失属性返回值（test 源集稀疏检出缺失）、Hilt 入口点公开类、PendingIntent.getForegroundService（minSdk 26 恰可用）、WorkManager expedited+网络约束；通知 Hilt 新绑定、combine 三流重载。KeepAliveControls 契约已核：同包无参、调用点与保活开关同门控（isKeepConnectedOffered && !demo），gms 不展示。
- 真机待验：横滑手感阈值与横移+竖向翻页叠加观感、视频 Surface 跟随横移、chrome 不认领区小屏覆盖；一加划掉后台实际存活/补到延迟、电池对话框与自启动跳转；频道默认关对既有用户的观感（升级后频道通知默认停，设置可开）。
- 7.3 转圈硬守卫/评论三态/角标未触碰相关路径，不回归预期。
