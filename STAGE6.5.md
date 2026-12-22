# Stage 6.5 — 用户录屏 6 条（消息拉伸/顶栏假玻璃/菜单背景/白边/进频道卡/模糊马赛克）

## 1. 消息模糊异常有拉伸（滚动时气泡内壁纸纵向拉伸、错位）

- 根因：`glassBody` effects 顺序错。`blur()` 先执行——它把 padding 抬到
  内核 reach、并按内核自适应设置 `downscaleFactor`；随后代码把 Half 档
  的 `downscaleFactor` 强行改成 2。模糊链的步长按一个 texel 尺寸算、
  采样却在另一个 texel 尺寸上，采到的壁纸被涂抹/拉伸，滚动时与真实
  壁纸对不齐。且 padding 只抬 40dp，折射量（默认 28dp，用户可调到
  56dp）+ 消息模糊（默认 14dp）超出时边缘 clamp 拉丝；lens 在 blur
  之后抬 padding 还会触发 effects 块重跑重建链。
- 改动（`core/ui/.../glass/LiquidGlass.kt` glassBody）：padding 一开始
  就抬到 `max(40dp, 折射量, 模糊半径)`；Half 档 `downscaleFactor=2`
  在 `blur()` 之前预设，`blur()` 在其基础上自适应；blur 之后不再覆盖
  `downscaleFactor`。blur、lens（uniform 按最终 factor 除）、录制层
  共用同一 texel 尺寸，气泡采到的就是该位置的真实壁纸。
- 底栏（Full 档）路径不变：无模糊时 factor=1，有背景模糊时仍由
  `blur()` 自适应；padding 抬高只扩大采样区、lens 几何同步，不改观感。
- 回退点：恢复 effects 旧顺序（blur 后强制 Half=2、padding 40dp）。
- 验收：文件/媒体多的频道快速上下滚动，气泡内壁纸与气泡外壁纸连续
  对齐、无纵向拉伸、无气泡间错位重叠；消息模糊 0/14/24 三档都对齐。

## 2. 顶部信息栏假液态玻璃（按钮真、栏身假）

- 根因：双层叠纱。聊天顶栏走 `GlassMaterialTopAppBar` mirror，mirror
  给整条 bar 铺了一层全宽 TopBar strip（alpha 0.35，Half 采样）；
  标题胶囊（Selected tint 0.32）和圆钮再在 strip 之上采样。两层 tint
  叠加把折射盖没，栏身读作扁平半透明假玻璃；圆钮小、lens 覆盖整钮，
  所以按钮看着是真的。这与 stage 3.3 定下的「无整条 sheet、标题胶囊
  + 圆钮悬浮」设计相矛盾，是 mirror 后来叠回去的。
- 改动：`ChatTopBar` 两处 TopAppBar 传 `glassEnabled = false`（6.1 已
  有的开关，媒体页同款），去掉 strip；`ChatTitle` 标题胶囊 tint
  `Selected(0.32)` → `Surface(0.05)`，与圆钮、置顶条同档。标题胶囊与
  按钮同为 canonicalGlass Half 真折射，采 screenBackdrop（身后壁纸+
  消息），一层材质。选择模式标题本来就是 Surface，同受益。
- 回退点：去掉 `glassEnabled = false`、标题 tint 改回 Selected。
- 验收：聊天页顶部标题胶囊边缘能看到壁纸/消息折射弯曲，与两侧圆钮
  同材质；消息从顶栏下方滚过时胶囊内可见其移动；标题文字可读。

## 3. 长按菜单背景割裂（糊的是全局壁纸，不是当前聊天壁纸）

- 根因（两处）：
  a. 长按浮动菜单（回复/编辑/分享）在窗口内 overlay，但它在
     `ChatScreen` 里没有任何 `LocalGlassBackdrop` provider，落到
     app 级 backdrop——全局壁纸录制层。菜单组/表情条 Half 采样采的
     是全局蓝发图。
  b. 独立窗口的模态面（sheet/dialog/menu 容器）采不到录制层，
     `glassBody` 用模态快照玻璃，身体永远是全局壁纸模糊图，聊天内
     打开也一样。
- 改动：
  a. `screenBackdrop` 从 `ChatScaffold` 提升到 `ChatScreen`，
     `ConversationMenus`、`ChatSheets`、附件 sheet 都在
     `LocalGlassBackdrop provides screenBackdrop` 内——菜单采当前聊天
     壁纸+身后消息，与顶栏胶囊/置顶条同一位置关系。
  b. 新增 `LocalGlassModalSnapshot`（LiquidGlass.kt）：聊天内提供
     当前聊天壁纸的快照位图，模态容器优先糊它，无快照（聊天外/未
     捕获）才用全局壁纸。快照由
     `ConversationModalSnapshotProvider`（ConversationWallpaper.kt）
     在进聊天约 450ms 后（不在转场帧内）把聊天壁纸层画进 90×195dp
     离屏层捕获一次；壁纸/相册图/主题变化时重捕，旧快照保留到新
     的落地。`ChatRoute` 在壁纸 provider 内包住整个会话，route 级
     sheet/dialog（转发、表情包、删除确认等）同受益。模态模糊量沿用
     `16 + 壁纸模糊`（封顶 24），与全局快照同一公式。
- 回退点：菜单 provider 去掉、快照 provider 去掉（模态自动回全局）。
- 验收：聊天壁纸与全局壁纸不同时，长按消息菜单背景是当前聊天壁纸
  （+身后消息），不再出现全局图；聊天内打开转发/删除/表情 sheet，
  容器身体同为聊天壁纸模糊；聊天外（设置等）弹窗仍是全局壁纸。

## 4. 白边可调

- 改动：`GlassParams.rimIntensity`（默认 1.0，范围 0..2，持久化
  `gp_rim_intensity`，恢复默认随 `GlassParams()` 一并重置）；
  `drawGlassHighlight` 的 rim alpha 乘该参数（高光强度滑杆仍同乘，
  两者独立）；设置→外观→液态玻璃新增「白边强度」滑杆（高光强度
  之下，实时生效）。默认 1 时 rim 与改前逐像素一致，底栏观感不变；
  0 = 无白边，2 = 白边加倍（alpha 封顶 1）。这是特皮本人要求的
  可调项，默认仍是 canonical 零描边配方，不私加白边。
- 回退点：删参数与滑杆，drawGlassHighlight 恢复只乘 highlight。
- 验收：拖白边强度 0→2，全 app 玻璃白边实时从无到明显增强，底栏
  同步；杀进程重进数值保留；恢复默认回 1.00 且观感与 6.4 一致。

## 5. 点进频道卡一瞬、不跟手

- 根因：消息延后组装的门从没真正等过 cover 滑入。聊天从列表打开走
  CoveringPanes cover，不是 Nav 目的地；`rememberEnterSettled` 看的
  是 Chats 页签的 Nav transition，它早已 Visible，于是第一帧就
  settled。且 `rememberShowsMessages` 对内存中已有历史的对话
  （频道常驻）直接 bypass。结果：点击后等的那一帧里整页+消息列表
  （频道媒体/文件气泡每条一个 Half backdrop 节点）同步组装，滑入
  动画迟迟不能开始，读作卡一瞬；返回不组装新内容，所以流畅。
- 改动：
  - 新增 `LocalCoverSettled`（EnterSettled.kt）：CoveringPanes 给
    cover 内容提供「滑入已近乎落定」信号（iOS 曲线 eased progress
    ≥ 0.92 的慢尾段，或 coversFully）；`rememberEnterSettled` 同时
    等 Nav transition 与 cover 门。
  - `rememberShowsMessages`：在 cover 内时取消内存 bypass，消息等
    滑入慢尾段再组装。页面本体（壁纸、标题胶囊、输入栏）点击后
    立即跟手滑入，消息随后补齐；不靠 fade 掩盖，曲线/时长
    （push320/pop280、视差 -25%、暗幕 0.10）未动。
  - pushed 目的地（话题页等）保持原内存 bypass；详情双栏无 cover，
    不受影响；恢复进程时 cover 已落定，消息不等。
- 回退点：去掉 LocalCoverSettled 提供与 bypass 条件。
- 验收：从列表点进媒体多的频道，页面立即滑动跟手、无静止顿挫，
  消息在滑入尾段出现；连点多个对话/频道一致；返回仍流畅；冷启动
  恢复到聊天时消息直接在。

## 6. 模糊逻辑错误（壁纸模糊拉大变马赛克方块）

- 根因：`drawCustomBackground`（5.6 的降采样模糊）把裁剪图一步
  过滤缩小到最终小图（模糊 20 时约 1/19）。单步双线性缩小每个输出
  像素只采样 2×2 texel 邻域，小图是混叠的点采样；再放大显示，
  点采样就成了马赛克方块，不是平滑模糊。
- 改动（LiquidGlass.kt `drawCustomBackground`）：真平滑模糊三步——
  (1) 逐级减半过滤缩小（每步是真 2×2 平均，合起来是 mip 链）；
  (2) 小图上做真高斯模糊（复用 core/ui/image 的 `gaussianBlur`，
  sigma 随滑杆增大，0.8..6；小图仍大时跳过，mip 链已平滑且省
  主线程）；(3) 过滤放大 + 边缘过扫描。数值越大图越小、sigma 越
  大，单调更糊，无方块、无条纹、无拉伸。缓存键含模糊值，拖动时
  按步重建（小图，成本低）。
- 三个模糊参数语义（复核后写死，互不串扰）：
  - 背景模糊 `gp.blur` 0..12：只糊非气泡玻璃面采样的身后场景
    （底栏、顶栏、行、卡片等 Half/Full 面）。不影响气泡、不影响
    壁纸本体。
  - 消息模糊 `gp.messageBlur` 0..24：只糊消息气泡采样的身后聊天
    壁纸。不影响其他玻璃面、不影响壁纸本体。
  - 壁纸模糊 `gp.backgroundBlur` 0..20：只糊全场景壁纸本体
    （全局壁纸图本身，含模态快照身体的 `16+` 叠加公式）。不影响
    任何玻璃采样半径；聊天内部壁纸不吃它（对话内部除外规则不变），
    聊天模态快照的模糊量仍按同一公式取它。
  三者都是数值越大越糊；设置页 update 走当前 params transform
  （5.6 已修），拖一个不回滚其他。
- 回退点：drawCustomBackground 恢复单步缩小。
- 验收：壁纸模糊拉到 15–20，整图平滑柔化、无方块网格；从 0 慢慢
  拉大，糊度单调递增；分别拖三个模糊滑杆，只有各自对象变化，
  数值互不跳动。

## 改动文件

- `core/ui/.../glass/LiquidGlass.kt`（1/3b/4/6：effects 顺序与
  padding、LocalGlassModalSnapshot、rimIntensity、真平滑壁纸模糊）
- `core/ui/.../transition/EnterSettled.kt`（5：LocalCoverSettled）
- `core/ui/.../component/CoveringPanes.kt`（5：提供 cover 门）
- `feature/chat/.../ui/ChatTopBar.kt`、`ChatTitle.kt`（2）
- `feature/chat/.../ui/ChatScreen.kt`（3a：backdrop 提升+provider；
  顺带删了两行既有重复 import）
- `feature/chat/.../ui/wallpaper/ConversationWallpaper.kt`（3b：快照
  provider）
- `feature/chat/.../ui/ChatRoute.kt`（3b：包住会话）
- `feature/chat/.../ui/MessagesAfterEnter.kt`（5：cover 内不 bypass）
- `feature/settings/.../home/GlassSettingsSection.kt`（4：白边滑杆）
- `STAGE6.5.md`（本文件）

## 风险（本地无 Java，靠 CI）

- 新 import：LiquidGlass 的 `gaussianBlur`（core/ui/image 的 internal
  函数，同模块可见）；ConversationWallpaper 的 graphicsLayer 捕获
  一组（rememberGraphicsLayer/drawLayer/drawWithContent/alpha/size/
  dp/ImageBitmap/LaunchedEffect/withFrameNanos）；ChatScreen 的
  GlassBackdrop 类型；ChatRoute 的 ConversationModalSnapshotProvider。
- 签名变更：ChatScaffold 新增首参 screenBackdrop（仅 ChatScreen 一
  处调用，已同步）；CoverLayer 改尾随 lambda（content 本就是末参）。
- 快照捕获：alpha 0 离屏层 record + toImageBitmap，450ms 后执行；
  若壁纸图那时还没加载完，快照可能是占位色，模态身体偏素但不再是
  全局图；捕获失败自动回退全局快照。捕获盒 90×195dp 在横屏/分屏
  下不撑布局（小于常见窗口高）。
- effects 顺序：Half 面在有模糊时 downscaleFactor 可能由 blur 自适应
  到 >2（录制更便宜、采样更糊一点，是 blur 本意）；无模糊时与改前
  一致。padding 抬高增加每面采样区面积（折射量调很大时更明显），
  滚动帧率真机看。
- 消息延后：滑入期间消息区是壁纸+空 sheet（骨架），尾段消息出现时
  走既有 StateCrossfade；若真机觉得出现太晚，把 0.92 阈值调低即可，
  一处常量。
