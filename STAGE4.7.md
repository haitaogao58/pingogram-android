# Stage 4.7：切页签鬼影修复

用户录屏逐帧（真实账号，对话/代理/通讯录/设置来回切）：新页半透明，
上一页内容透过新页可见（代理页透对话列表、通讯录空状态透对话列表、
设置透对话），大标题与上一页标题/状态栏重叠，底栏标签重叠涂抹。
切页签本应是不透明整页切换（stage 4.0 定版）。

## 根因（两份，叠加）

1. **页签页根透明**：对话/通讯录/代理三页根部不画背景，靠 app shell
   在 NavHost 后面画一层极光；sheet 白纱 4.4 已降到 0.10、surround
   0.08。NavHost 切换时新旧两页会同帧组装（AnimatedContent 叠放），
   新页透明处（间隙、薄纱、空状态大面积空白）旧页直接透出 = 鬼影。
   设置页根部本就有 `glassAuroraBackground()`，所以它透的是滑动中的
   对话页（见下），不是自身透明。
2. **回对话页签走了 pop 滑动**：`popEnterTransition` 无条件
   `pagePopEnter()`。切回对话页签是 popUpTo 起始页的回栈 pop，于是
   对话页从 -25% 视差位滑入 280ms，而离开页签的 exit 是 None
   （整页静止留在下面），滑动全程两页叠放；标题、底栏采样记录
   （contentBackdrop 录到两页）一起涂抹。stage 4.0 的「页签瞬间
   不透明切换」只做到了 enter/exit 两个方向，pop 方向漏了。

大标题压状态栏是 4.5 已修的 insets（录屏为 4.5 前的包），本版核实
morph 过程：`MorphTabHeader` 外层 `statusBarsPadding()`，标题
graphicsLayer 只在该盒内 morph，不进状态栏区域。

## 改动

- 对话（`ChatListScreen` 根 Box）、通讯录（`ContactsScreen` Scaffold）、
  代理（`ProxyScreen` 根 Box）页根加 `glassAuroraBackground()`：
  不透明极光层（底色渐变 + 光晕），与设置页同款。极光位图是 4.3 的
  进程级共享缓存，与 shell 那层同像素、整页对齐，替换而非叠加，
  不会变艳（4.3 代理页色块是第二份更强的配方，已不在）；行/卡片
  仍采 backgroundBackdrop 记录折射极光，不受影响。归档页同走
  ChatListScreen，一并变不透明（push 页本就该不透明）。
- `PingogramNavHost`：新增 `isTabSwitch()`（两端都是顶层页签），
  popEnter/popExit/predictivePop 两方向对页签切换一律 None。
  页签四方向（进/出/pop 进/pop 出）全部瞬间不透明切换；推入页
  （聊天、设置子页、搜索等）的 push/pop 滑动不变。
- 底栏标签：此前选中标签一帧弹出/消失，图标宽度与玻璃指示器却在
  弹簧动画，瞬时标签压在滑动指示器上读作重叠涂抹。标签改与图标
  同弹簧 reveal（宽度 fastSpatial + alpha fastEffects），常组装只测
  一次，未选中时移出语义树（图标命名页签）。底栏 canonical 材质、
  采样档不变；采样源 contentBackdrop 在页签瞬间切换后只录新页。

## 验收

- 四页签来回快速切：无半透明叠加帧、无上一页透出、无标题重叠。
- 切回对话页签不再滑动，直接整页出现；点对话进聊天、返回滑动如常。
- 底栏指示器滑动时标签展开/收起顺滑锐利，不重叠涂抹。
- 对话行/通讯录行玻璃折射极光、列表背景可见性与 4.4 一致；
  代理页无色块翻倍；下拉大标题全程不进状态栏。

## 风险

- 本地无 Java 未编译靠 CI：改动为 modifier 链与转场判定，无新 API。
- 每页多一层全屏极光 blit（共享位图），overdraw +1 层；shell 那层
  在页签页下被完全盖住，属浪费但换不透明保证，帧率真机看。
- 标签常组装：未选中标签文字被 reveal 裁到 0 宽 + alpha 0，
  大字体下 autoSize 测量与此前一致。
