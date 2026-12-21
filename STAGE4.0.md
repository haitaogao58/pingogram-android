# Stage 4.0 动效从零重做（2026-12-22）

念海指令：「动效从零开始做就行，动画之类的」。范围：只推倒动效/转场
系统，玻璃（stage2.6 够门槛、底栏样板参数）与功能不推倒。
stage3.3–3.8 叠补丁被真机判「都还是不行，基本上都没有修复」，
本轮先审计、整层拆除、换一套单一系统，不再在旧层上调数值。

## 审计结论：旧动效层为什么结构性不行

1. **三套页面转场并存，各动各的。**
   - NavHost 推送页：中心带 `expandVertically/shrinkVertically`
     （Motion.kt centerExpandEnter/Exit）——这是**布局动画**，每帧改
     容器高度，Scaffold/列表/backdrop 记录层跟着 relayout/resize。
   - 对话页（CoveringPanes）：graphicsLayer 中心带 clip
     （CenterBandShape），与 NavHost 那套同名不同实现。
   - 预测返回：scale 0.9 + fade（predictiveBackPopExit），与按键返回
     的中心带 fold 不是同一条路，手势和按键观感不一致、割裂。
   - 全屏页 fade spring、页签 fade-through 残留、设置搜索 crossfade、
     docked 搜索 fade：全屏级转场至少五种 spec。
2. **页是半透明的，转场必鬼影。** ContentSheet alpha 0.52、
   settingsPageColor alpha 0.52，页根不画背景，靠壳层 aurora 透上来。
   转场时上层页的半透明 sheet 盖在下层页内容上，下层文字透出来——
   双页重叠/鬼影的结构根源，调时长曲线治不了。背景在壳层静止、
   前景在动，也是「背景有延迟/背景晚到」的根源。
3. **下拉大标题每帧改布局。** MorphTabHeader 的 layout 高度随
   collapsedFraction 变，Scaffold topBar 高度每帧变；PullRevealRow
   在 fraction>0 时才进 composition（首次下拉现 compose 两个玻璃
   钮）；通讯录 action group 用 layout 高度动画；body 用 layout
   offset。每帧 layout + 首次 compose = 下拉掉帧。
4. **搜索键盘与转场并发。** SearchRoute 进场立刻 requestFocus，
   键盘在转场中升起；Scaffold contentWindowInsets union ime，
   返回时 ime inset 动画与页面 fold 叠加，每帧 relayout 列表——
   键盘错位、返回空白的结构嫌疑。
5. **底栏两条时钟。** FloatingNavigationBar position 与 alpha 两个
   Animatable、两个 spring spec；页面转场又是第三条。进对话时
   页面、底栏、背景三速。
6. **backdrop 记录在转场帧开关。** 壳层 contentBackdrop 只在页签
   可见时记录：push 第一帧 currentTab 变 null 记录停，底栏采样
   冻结；pop 第一帧记录恢复，全屏记录成本砸在转场帧上。
7. **进退时长不同（300/260）**，打断逆向时速度跳变；返回触摸被
   正在 fold 的中心带挡住中段。

## 新系统：一页一层、一条进度、线性平移

一句话：**整页（背景+内容同层）只做 translationX 线性平移，
一个 token、零 fade、零 scale、零 clip 带、零布局动画。**

- 唯一 token：`PageMotion`（core/ui/theme），时长 260ms 进退同值，
  LinearEasing。push：新页从右全宽滑入，旧页静止不动（一件东西动）；
  pop：旧页向右全宽滑出，新页静止在下；预测返回 seek 同一条
  slide-out，手势进度=平移进度，松手同速续跑/取消同速返回；
  页签/auth 切换同帧不透明切换，底栏指示器弹簧承载动效；
  全屏页（故事/扫码/miniapp）同 slide，不再 fade。
- **每页根部自带不透明 aurora 背景**（glassAuroraBackground，
  缓存位图 blit，静止时与壳层 aurora 像素对齐、无视觉差），
  背景随页一起平移：背景前景同层同帧，半透明 sheet 只透自己
  页的 aurora，转场无鬼影、无空白帧。
- 对话覆盖层（CoveringPanes）同一模型：cover 只做 translationX，
  进度一条 Animatable；预测返回平移跟手（不再 scale）；返回
  第一帧 cover 不再吃触摸，露出的列表立刻可滑；点开立刻返回
  同一 Animatable 逆向、同速、可打断。
- 下拉大标题改 draw 阶段：header 布局高度恒定（collapsed），
  标题 scale/translation、副标题、快捷钮、action group 全部
  graphicsLayer 读同一 reveal 进度；body 用 graphicsLayer
  translationY 下移；快捷钮常驻 composition（alpha 0），
  首次下拉不现 compose。每帧零 layout、零 recompose。
- 底栏显隐一条进度、linear 260ms、只 translationY 无 alpha，
  与页面转场同 token。
- 搜索：聚焦等进场落位后（rememberEnterSettled）；返回先清焦点
  收键盘再 pop（不等键盘动画）；退出转场开始即收键盘（系统
  返回/手势同路）。设置搜索/docked 搜索 crossfade 改同帧切换。
- backdrop 记录在转场期间保持（visibleEntries>1），底栏采样
  不冻结、记录成本不砸在单帧开关上。
- 弹簧只留：按压 Q 弹、底栏指示器、sheet/menu/dialog 小弹出、
  列表 item placement、folder 手势 settle。玻璃参数、底栏四
  页签固定等宽槽、全局玻璃口径不动。

## 拆除清单

- Motion.kt：centerExpandEnter/Exit、predictiveBackPopExit/Enter
  （scale+fade）、fadeThroughEnter/Exit、sharedAxisXEnter/Exit 删除。
- CoveringPanes：CenterBandShape clip、predictive scale、coverAlpha
  淡入逻辑删除。
- GlassSprings：navEnter/navExit/navLinearEnter/navLinearExit 与
  NAV_ENTER_MS/NAV_EXIT_MS 删除，页面时钟只归 PageMotion。
- PredictiveBackFade.kt 及其测试删除。
- PingogramNavHost/ChatsExtraPane/SettingsListDetail：转场全部
  收敛到 PageMotion 一处定义。
- PullReveal/TabHeader morph：TopAppBarState heightOffset 驱动、
  rememberCollapsedPadding、layout 高度/offset 动画删除。
- FloatingNavigationBar 双 Animatable 删除。
- stateCrossfade 在设置搜索的用法删除（其余小状态 crossfade 保留）。

## 验收对照（bug 1–13，真机为准）

1. 下拉标题：draw 阶段平移缩放，装上看下拉是否还掉帧。
2. 搜索等进出：不透明页+零 fade+键盘时序，装上看搜索进出、
   设置子页、资料页是否还空白/鬼影/键盘错位。
3. 返回触摸：slide 露出即触摸、cover 返回不吃触摸，看返回后
   立刻滑列表。
4. 点开立马返回：同一进度逆向，看跟手与动画保留。
5/8. 线性：全屏转场只有 linear tween，看匀速。
6/11. 背景同层：页根 aurora 随页动、页签同帧切换，看背景
   是否还晚到。
7. 首次点击：shader 预热保留、进场前 compose 门保留，看冷启动
   第一次点对话。
9. 头像扩散：本轮不做（已判割裂），整页统一 slide。
10. 返回逆向 slide，不闪。
12. stage3.8 旧层整层拆除，不是叠补丁。
13. 120 帧/设置滑到底：转场零 layout、header 零 layout、
   记录不开关；装上看设置滑到底与整体帧感。

编译通过不等于效果成立，等念海真机验收。

## 交付记录（2026-12-22）

- 私有仓 `haitaogao58/liquid-glass-telegram` main 提交
  `6c5408dff5ff0183b87ea57342eb3214394499e4`，GitHub Actions
  CI run 50876666226 success（assembleFossDebug，仅 arm64-v8a）。
- APK：`LiquidGlassTG-stage4.0-debug.apk`，78,367,273 字节，
  SHA256 `c7031c6148335b77e5023604d24cc952a8f8a8e811fa3bbcc8b1ef88f4cb4d3a`，
  lib 目录只有 arm64-v8a。
- 旧 fork `haitaogao58/pingogram-android` 同步提交
  `87d42102c19e0020afe0b6d92de3ac84171140bd`（同步前 fork head
  为 ff21d950，与本地有漂移，本次以本地树为准对齐）。
- 构建途中修了三处编译错误（coverMotion 的 layoutDirection、
  KeepUntilTransitionsFinished 为 internal 改零偏移 slide、
  两文件 import 位置、ForumTabs ExitTransition 未限定名），
  均已在上述成功 run 中验证编译通过。效果等真机验收。
