# Stage 6.6 — 转发闪退（致命）+ 长按菜单霜化

## 1. 长按点「转发」直接闪退（优先级最高）

- 根因（静态定位，未真机验证）：6.5 的聊天模态快照
  `ConversationModalSnapshotProvider` 用
  `GraphicsLayer.toImageBitmap()` 捕获聊天壁纸，产出的是
  **HARDWARE 位图**。独立窗口模态容器（Sheet/Menu/Dialog tint）
  在 `glassBody` 里把快照交给 `drawCustomBackground(快照, 16+…)`
  做身体，6.5 的真平滑模糊用**软件 Canvas** 把源图逐级缩小
  （mip 链）；软件画布拒绝硬件源图，抛
  `IllegalArgumentException: Software rendering doesn't support
  hardware bitmaps`，且发生在绘制阶段、无人捕获，进程直接死。
  长按菜单本身是窗内 Half 采样、不走快照，所以菜单能开；
  一点「转发」打开转发 sheet（Sheet tint）第一次糊快照就崩。
  同根因入口：删除确认 dialog、「在其他对话中回复」sheet、
  分享/转发选对话、表情包 sheet 等一切聊天内模态容器，6.5
  全部中招，只是转发最先被点到。
- 修复（双层防御）：
  a. 捕获侧（`ConversationWallpaper.kt`）：快照交付前把
     HARDWARE 位图 `copy(ARGB_8888)` 成软件位图（捕获盒
     90×195dp，一次性小拷贝）；捕获失败记 Log（tag `BGlass`），
     快照保持 null、模态回全局壁纸身体，不崩。
  b. 绘制侧（`LiquidGlass.kt` `drawCustomBackground`）：源图
     是 HARDWARE 时先转软件拷贝再进 mip 链（全局壁纸若哪天
     变成硬件解码同受益）；源图已回收/拷贝失败/模糊链任何
     异常都捕获记 Log，降级为锐利原图垫在模态 tint 下绘制，
     绝不因模糊崩溃。缓存键加源图尺寸、缓存位图回收检查。
- 回退点：捕获侧恢复直接交付 `toImageBitmap()`、绘制侧去掉
  转换与 try/catch（即回到 6.5 崩溃状态，不建议单独回退）。
- 验收：长按任意消息 → 转发 → 选对话界面正常打开 → 勾选
  一个对话 → 发送成功、回到聊天看到转发提示；再长按 →
  删除（确认 dialog 打开不崩、取消）；长按 → 在其他对话中
  回复（选对话 sheet 打开不崩）；聊天内打开表情包/附件
  sheet 不崩。模态身体仍是当前聊天壁纸模糊（6.5 修复保留）。

## 2. 长按菜单玻璃霜化（不能穿透这一层）

- 根因：菜单在 6.5 后采当前聊天录制层（壁纸+消息）是对的，
  但采样模糊只吃「背景模糊」滑杆（默认 0、特皮当时 1.2），
  菜单组 tint 又是 Selected（0.32）。菜单外的会话被
  `blurBehindMenu` 糊了 16dp，菜单内采的却是锐利录制层，
  下层气泡文字锐利穿透、与菜单文字叠在一起。
- 改动：
  - 新增 `LocalGlassFrosted`（LiquidGlass.kt，与
    LocalGlassModalSurface 同模式的层标记）：长按 overlay
    （`MessageActionsMenu` 整个 Box：菜单主体组、底部删除组、
    表情反应条及其按钮）提供 `true`。
  - `glassBody` 采样模糊公式：气泡 tint 仍只吃消息模糊
    （被举起的消息不变）；霜化层非气泡玻璃吃
    `min(24, 16 + 背景模糊)` dp——16 是下限（与菜单外会话
    的 16dp 模糊同一量，菜单内外是一片霜化场景），背景模糊
    滑杆调低也不能锐利穿透，调高仍在此之上叠加。模糊走
    6.5 修好的同一 effects 链（padding 预抬、Half factor
    预设、texel 一致），只变半径，无拉伸、无马赛克；
    canonical tint/rim/折射保留，边缘仍有折射弯曲。
  - 菜单组 tint Selected（0.32 secondaryContainer）→ Menu
    （0.52 surface，与全 app 下拉菜单同一角色），文字对比
    提升；仍是薄 tint 玻璃，不是实心板。表情条保留
    Selected（emoji 不需要文字对比），但同吃霜化下限，
    条内按钮也一样，不再锐利采样。
- 同类审计（不重复叠加）：聊天内 sheet/dialog/下拉菜单/
  转发分享等独立窗口模态容器走 Menu/Sheet/Dialog tint，
  身体是壁纸快照模糊 16dp+（`16 + 壁纸模糊` 封顶 24）+
  0.52–0.58 tint，下层文字本就不在身体里，已霜化，本版
  只修其崩溃（第 1 条）不叠模糊。窗内其他菜单容器
  （MoreMenuGroups、PressedLinkMenu、SelectionSaveMenu 等）
  都是 Menu tint + Fallback 快照身体，同上。消息气泡、
  聊天顶栏胶囊、置顶条、悬浮底栏清晰度未动。
- 回退点：去掉 overlay 的 `LocalGlassFrosted provides true`
  （霜化下限失效）、菜单组 tint 改回 Selected。
- 验收：长按文件多的频道里一条文件消息，菜单主体组和
  删除组下层文字不可辨认（只剩色块氛围），菜单文字清晰，
  菜单边缘仍有折射；表情反应条下层不锐利穿透；把背景
  模糊拉到 0 再长按，依然霜化；拉到 12，菜单更糊；
  被举起的消息本身清晰度与 6.5 一致。

## 改动文件

- `core/ui/.../glass/LiquidGlass.kt`（LocalGlassFrosted +
  霜化模糊下限；drawCustomBackground 硬件位图转换 +
  异常降级 + Log）
- `feature/chat/.../ui/MessageActionsMenu.kt`（overlay 提供
  霜化层；菜单组 tint 改 Menu）
- `feature/chat/.../ui/wallpaper/ConversationWallpaper.kt`
  （快照转软件位图 + 失败 Log）
- `STAGE6.6.md`（本文件）

## 风险（本地无 Java/SDK，未编译、未真机验证）

- 崩溃根因是静态定位：链路（转发 sheet → Sheet tint →
  drawCustomBackground(快照, 16+) → 软件 Canvas 画 HARDWARE
  位图）与「菜单能开、点转发才崩」的现象严丝合缝，且 6.5
  前模态身体是 BitmapFactory 解码的软件图、从不崩。若真机
  仍崩，Logcat tag `BGlass` 有捕获/模糊失败日志可定位，
  且模糊失败已降级不崩，崩点只会是别处。
- 新 import：LiquidGlass 的 `android.util.Log`；
  ConversationWallpaper 的 `android.graphics.Bitmap`、
  `android.util.Log`、`asAndroidBitmap`、`asImageBitmap`；
  MessageActionsMenu 的 `CompositionLocalProvider`、
  `LocalGlassFrosted`。无签名变更。
- 霜化半径 16dp 起：菜单组面积大、Half 采样，blur 自适应
  downscale 后成本可控；打开菜单动画期间帧率真机看。
- 菜单组颜色从粉色 Selected 变为中性 Menu surface，是
  可见变化；若特皮不喜欢，tint 改回 Selected、只留霜化
  下限也成立（文字对比略弱）。
