# Stage 3.4（2026-12-21）动效升级：学 KernelSU Manager

念海原话：「动效不太行，你可以去找一下GitHub上面优秀的动效以及过渡动画」；
定调：「对学ksu的也就差不多了，ksu的动画还是挺不错的」。

## 调研（出处）
- **KernelSU Manager**（tiann/KernelSU，manager Compose UI）为主要样板：
  - 页面/pager 导航弹簧：PR #3492「manager: use spring animation for pager
    navigation」，MainPagerState.springAnimateToPage，stiffness=322.2、
    dampingRatio≈0.9（由阻尼模型 k=322.2、c=32.31 映射）。
  - 液态底栏：manager/.../ui/component/bottombar/BottomBarMiuix.kt +
    ui/component/miuix/animation/DampedDragAnimation.kt、
    InteractiveHighlight.kt（改自 Kyant0/AndroidLiquidGlass）：
    value spring(1f,1000f)、velocity spring(0.5f,300f)、
    pressProgress spring(1f,1000f)、scaleX spring(0.6f,250f)、
    scaleY spring(0.7f,250f)；InteractiveHighlight 按压 spring(0.5f,300f)。
  - tab 切换 cross-fade、详情页 slide+fade、预测返回（PR #2675）：
    方向不照搬（念海定型中心上下铺满），弹簧手感照搬。
- **miuix**（compose-miuix-ui/miuix）：folmeSpring(damping,response)，
  stiffness=(2π/response)²；GlassMotion 底栏指示器 lead/trail 双弹簧
  拉伸胶囊、菜单 opacity 200ms in/150ms out、dropdown fade 50/200ms；
  miuix-nav 导航临界阻尼、clampOvershoot 不过冲；overscroll 回弹
  spring(1.0,246.74)。
- **Kyant0/AndroidLiquidGlass**：LiquidButton 按压膨胀+tanh 限幅拖拽
  形变、LiquidBottomTabs 阻尼拖拽指示器（KSU 同源）。
- **Telegram 官方**（DrKLO/Telegram）：CubicBezierInterpolator
  EASE_OUT_QUINT、列表 item 250ms、sheet 250ms——只作时长参考。
- **Compose 官方**：spring 打断速度连续、预测返回跟手 seek。

## 落地（GlassSprings 中央动效表，Q弹滑杆继续驱动阻尼）
- navEnter spring(0.9,322.2)（KSU pager 原参数）、navExit spring(0.92,400)；
  导航阻尼下限 0.82/0.85，不过冲丢界面。中心上下铺满保留，
  expand/shrink 用同参数 + 不透明 scale 0.96→1 / 1→0.97 落位。
  对话 cover/uncover（ChatOverList）同 navEnter/navExit。
- 按压分进/出：pressIn spring(0.9,1000) 快速膨胀（KSU pressProgress），
  pressOut spring(0.55,300) 弹性释放（KSU InteractiveHighlight）。
  GlassButton/GlassIconButton 全局生效。
- 底栏指示器：单 Animatable lead spring(0.7,250)，速度驱动胶囊
  横向拉伸（上限 +22%）+纵向 squash，layer 阶段读不重组；
  选中图标 pop 放大 1.12。固定等宽槽不变长（静止）。
- 下拉标题 morph：展开 pop 不变，收回改 overscroll 临界弹簧
  spring(1,246.74) 不过冲；fraction 仍只在 layer/layout 读（3.3 不回退）。
- 菜单/sheet/dialog pop：popupEnter spring(0.82,380)、
  popupExit spring(0.9,500)，scale 起点下限 0.8/0.85 不从 0 弹。
- 列表 item placement：spring(0.9,322.2)（KSU pager 同族）。

## 约束自查
跟手可打断（spring 速度连续）、返回即时触摸（3.3 退出第一帧穿透不变）、
无空白鬼影（不透明带+下层保留不变）、120Hz（动效只动 layer/placement，
不新增记录层）、全局一体（阻尼全走 Q弹滑杆同一份 GlassParams）。
真机验收为准，不宣称达标。
