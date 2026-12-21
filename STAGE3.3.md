# Stage 3.3（2026-12-21）下拉掉帧 + 聊天顶栏横条 + 中心展开转场

念海原话：「效果还可以」但录屏里对话页下拉标题变大/回弹明显掉帧（澄清：是掉帧不是重叠）；
聊天页「顶部头像区简化成一个圆角长条玻璃，横排包裹头像+频道/群名称+多少人在线」；
「点开组件或对话时，新页面从中间往上下铺满屏幕，不要从右边推出来，返回逆向收回」。

## 下拉掉帧根因（逐帧开销排查）
1. Scaffold 内容每帧重组+整列表重排：顶栏变高 → innerPadding.top 每帧变 → ChatListBody/ContactsBody
   每帧重组，列表盒变矮 → LazyColumn 视口每帧 resize、可见行全部重测重排。
2. aurora 位图每帧重建：记录层盒高度每帧变，drawWithCache 按尺寸失效，10 个全屏径向渐变
   每帧重新光栅化进新位图（stage3.2 的缓存被尺寸变化打穿）。
3. fraction 在 composition 阶段被读：PullRevealRow（下载/收藏钮）与通讯录顶栏
   （Invite/My QR/Scan）每帧重组整行玻璃按钮。
4. 标题 morph 在 layout 阶段读 collapsedFraction：每帧重测标题文本、重排顶栏。
5. backdrop 记录层每帧 resize+重录全屏（随列表盒变矮）。

## 优化（观感/滑杆一体不变）
- body 拿「collapsed 稳定 padding」（rememberCollapsedPadding：innerPadding.top 减 reveal
  距离，半 dp 取整防抖动），整段下拉是同一实例 → body 跳过重组；列表/文件夹条/提示盒/
  通讯录 body 改 layout 阶段 offset 位移（只改 placement，不重测、视口不变、记录层不 resize）。
  通讯录额外含动作组高度（layout 上报全高），位移与原来逐像素一致。
- aurora 位图 holder 复用：宽/主题/强度不变且够高就裁切复用，尺寸变小不再重光栅化。
- PullRevealRow / ContactActionGroup：fraction 只在 graphicsLayer/layout 读；composition
  只看 shown/interactive 布尔。下载/收藏钮未展开够时 disabled 但不 dim（disabledAlpha=1），
  静止时整行不组合，滚动不额外付 lens。
- MorphTabHeader 标题：测一次、放展开位，下拉只动 graphicsLayer 的 scale+translationY。
- 弹簧 settle 与手指同路（fraction 驱动 layer/layout），不触发重组。

预期：下拉每帧只剩 placement 位移 + 已有 lens 采样 + 记录层重绘（内容不变、尺寸不变），
重组/重测/位图重建/视口 resize 全部消除。真机 120Hz 验收为准，不宣称达标。

## 聊天顶栏横条
- 两种 header style 统一：一个横排圆角长条玻璃（头像 + 名称/人数·在线两行，fillMaxWidth，
  采样消息层），去掉居中竖排大卡（头像在上名字在下、成员簇）和整栏玻璃片；
  返回/动作/更多是各自的玻璃圆钮浮在消息上。详细样式保留额外动作钮（通话/静音/话题）。
- 顶栏高度两样式统一为紧凑高（原详细样式高出一截），选择模式标题同款长条玻璃。

## 中心展开转场（全局）
- 点开对话（CoveringPanes）：新页从中心圆角带上下展开铺满（graphicsLayer clip 带 +
  微 scale + alpha，下层淡出微缩），返回键逆向收回中心；预测返回手势保持跟手缩放。
  全程 layer 阶段，不重排、不 resize backdrop 记录。
- NavHost pushed 页（存档/搜索/设置页/资料等）、额外窗格、设置详情窗格、话题/线程、
  新故事步骤：centerExpandEnter/Exit（expandVertically/shrinkVertically 从中心，
  内容全尺寸测一次、只动 placement+clip），下层只淡出/淡入，不再左右推。
- tab 切换保持 fade-through，全屏页保持淡入淡出。

## 返回后触摸延迟 / 点开返回不灵敏（念海追加）
根因三处：
1. 点对话先等 prefetch：ChatTap 在单窗格时等消息预读（最长 CHAT_PREFETCH_TIMEOUT=150ms）
   才开始转场——点开有延迟、立马返回也像不响应。改：同帧打开，预读并行，消息在展开中落地。
2. 返回动画期间退出页盖在上面吃触摸：CoveringPanes 的 cover 在 uncover 全程全尺寸在上层，
   列表要等退出弹簧 settle（0 点几秒）才滑得动。改：way out 第一帧起 cover 内容进
   零尺寸内层 layout（照 OverlayNavigator GoingOut），只画不吃触摸，语义/焦点同步离开；
   列表即刻可滑。NavHost pushed 页同理靠 shrink 中心带缩小可触摸区。
3. 退出弹簧尾巴长：返回改 fastSpatialSpec（CoveringPanes 与 centerExpandExit），
   进场保持 defaultSpatial。转场可打断：Animatable/NavHost 本就可逆，返回优先。
