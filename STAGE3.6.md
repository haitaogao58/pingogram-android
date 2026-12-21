# Stage 3.6（2026-12-21）动效全面重构：从头像铺满屏幕

念海原话：「动效方面全面重构动画，多翻阅github，多参考UI源码，多问问ai，
多找多看。我真正想要的是点击对话之后，从这个头像铺满屏幕，返回的时候原样
回退，另外别的卡片只要带有头像或者标志的都要做这样的动效」。

## 调研（出处与采用方案）
- 官方 Compose 共享元素：SharedTransitionLayout + Modifier.sharedElement
  （同形元素）/ sharedBounds（容器 morph），配合 AnimatedContent/NavHost
  （developer.android.com「Shared element transitions in Compose」及
  Customize 页，Jetsnack 示例）。本仓已有这套（媒体查看器在用）。
- KernelSU Manager（tiann/KernelSU PR #3492、#2675）：页面/pager 弹簧
  stiffness=322.2、dampingRatio≈0.9，预测返回自定义转场。stage3.4 已
  照搬其弹簧到按压/指示器/弹出，本版保留。
- miuix/Kyant0：底栏液滴与按压形变，stage3.4 已落地，保留。
- **不采用**全屏 sharedBounds 容器 morph 做页面展开：stage3.3 致命 bug
  正是它——返回时共享元素先走、目标页未画，整屏空白只剩底栏+悬浮图标，
  双屏半透明 crossfade 鬼影，键盘 inset 不随缩放错位。官方机制把移动中
  的页面画在双屏之上的 overlay 并 crossfade，空白/鬼影是结构性的。

## 采用方案：手动原点展开（AvatarOrigins）
- 每个 Avatar（≤72dp 的行/卡片尺寸）发布自己的窗口 bounds 到
  AvatarOrigins 注册表；同 id 多个头像（行/标题/气泡）取最大者=被点的卡片，
  dispose 时撤下，关掉的聊天标题头像不会影到下次打开。
- 对话（CoveringPanes）：点开时捕获该行头像 rect，封面 clip 从头像圆
  线性长到全屏（圆角同步 morph 到方角），返回原样收回头像；预测返回
  手势 seek 同一个 clip，跟手回退，取消则原路返回。
- NavHost 推送页：按目标路由的 chatId/userId/id 查原点，
  originExpandEnter/Exit（expandIn/shrinkOut + 自定义 OriginAlignment）
  从头像位置线性展开/收回；无头像 id 的页面保持中心展开。
- 接入入口（带头像/标志的卡片）：对话列表行、搜索结果行、通讯录联系人、
  新建对话联系人、归档/头部页行、聊天标题头像→资料/群组信息、设置个人
  资料卡、成员/转发/投票等带头像行打开的聊天/资料页——凡 Avatar 发布的
  id 与目标路由 id 对应者自动生效，不逐入口接线。
- 线性第一保留：展开 300ms/收回 260ms LinearEasing，内容静止不缩放不
  淡入，背景前景同层同步；首次点击预热与首帧门（stage3.5）不变；
  返回第一帧触摸穿透不变。

## 空白鬼影防回归
下层全程不透明保留；目标页先组合画一帧再展开（stage3.5 首帧门）；
展开只是 clip 揭示已全尺寸排版的不透明页面，无 overlay、无 crossfade、
无整页 alpha；键盘 inset 不参与任何缩放。stage3.3 的失败路径不存在。

真机验收为准，不宣称达标：点对话从头像铺满、返回原样回退到头像、
通讯录/搜索/新建/资料/群组信息同理、线性不卡、首次点击不卡帧、
搜索反复进出无空白鬼影。
