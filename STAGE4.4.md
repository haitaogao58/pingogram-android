# Stage 4.4 — 对话列表背景极光可见、行玻璃可验证、通讯录行玻璃

用户真机反馈（Stage 4.3）：「对话列表没有背景，验证不了。」4.3 对话行已
Half 真折射极光，但列表页看不到背景，折射无从验证、玻璃感也出不来。

## 根因（背景链逐层核）

1. **极光配方太淡**：`drawAurora` 光晕 alpha 0.24–0.30 再乘默认
   `backgroundStrength` 0.30，实际只有约 0.08，近白。聊天页靠气泡和
   小胶囊的色散边缘才看得出，列表页整面被行盖住就等于没有背景。
2. **sheet 白纱**：对话列表 ContentSheet 4.3 降到 0.28，行间隙里还是
   一层白；surround 默认 0.30，列表边缘也发白。
3. **行 tint + 行距**：ChatRow tint surface 0.24 盖住行面透出的极光色；
   行距是 segmented 发丝缝（SegmentedGap/2），间隙几乎不露背景。
4. **通讯录**：行仍是 Fallback 不采样（4.3 注明未做），sheet 默认 0.52
   白纱，且 Scaffold 自己又画一遍极光与 app shell 叠加，可见场景与
   采样场景不一致。

## 改动

- **极光配方增强**（`LiquidGlass.kt` `drawAurora`）：同一套色相/位置，
  光晕、硬边形状、圆环、斜带 alpha 统一乘 boost——浅色主题 1.9 倍、
  深色主题 1.35 倍（深色底上饱和色本就显眼，防霓虹）。全 app 同一配方，
  聊天页一并增强；用户「背景强度」滑杆仍按比例缩放，调到 0 仍是纯色面。
- **对话列表**（`ChatListScreen.kt`）：sheet 白纱 0.28 → 0.10，surround
  0.30 → 0.08，行间隙和列表边缘透出极光流动。
- **行 tint**（`GlassTint.ChatRow`）：surface 0.24 → 0.16，行面透出折射
  的极光色；文字对比靠 tint + 极光本身的浅底，不加描边/白边。
- **行距**（对话 `ChatListItem.rowInsets`、通讯录
  `ContactsListItems.rowInsets`）：两侧 small(8dp) → medium(12dp)，上下
  发丝缝 → 3dp（行间 6dp）。内容 padding 同步扣减，文字位置不变。
  归档/社区/锁定行共用同一 rowInsets，一并生效。
- **通讯录行玻璃**（`ContactRow.kt`）：接 `GlassTint.ChatRow`（菜单打开
  时 Selected）+ `GlassSampling.Half`，采极光 backdrop，与对话行同款；
  同步状态行、邀请行（`ContactSyncItems.kt`）一并同款。
- **通讯录背景**（`ContactsScreen.kt`）：去掉 Scaffold 自画的第二遍极光
  （app shell 的极光即采样源，可见=采样）；sheet 白纱 → 0.10、
  surround → 0.08，与对话列表一致。

性能约束不变：行 Half 采样（每轴半分辨率），不回退扁平；极光仍是进程级
缓存位图 blit，增强只改栅格化时的 alpha，无每帧成本。行距变大后同屏行数
略减，采样面总数不增。

## 真机验收

1. 对话列表背景极光可见：行间隙、列表两侧和顶部能看到薄荷/紫/珊瑚/蓝
   色彩流动，不再是近白一片。
2. 滚动列表时行边缘折射跟随极光位置变化；色散滑杆调大，行边缘出彩虹
   分色，调小消失——证明真折射非贴图。
3. 行面透出极光色，标题/预览/时间文字仍可读（浅色、深色各看一遍）。
4. 通讯录行同款玻璃，背景极光同样可见，字母头与行不打架。
5. 列表滚动不掉帧（120Hz 观感与 4.3 持平或更好）。
6. 聊天页极光同步变浓但不抢气泡；背景强度滑杆仍可调回淡/关。

## 风险

- 极光增强是全 app 配方变化：设置等仍用默认 0.52 sheet 的页面背景也会
  更显色，真机看是否过艳；过艳先调 boost（浅色 1.9），不动结构。
- 行 tint 变薄 + sheet 变透后，强极光区域（珊瑚/蓝光晕正下方）预览
  次要文字对比度需真机确认；不够先把 ChatRow tint 回到 0.20，不加边。
- 本地无 Java 未编译，靠 CI；新 import 仅 `luminance` 与 `dp`。

## 官方 API 对接（2026-12-22）
Telegram app 已改名 BGlass（bglass），TELEGRAM_API_ID / TELEGRAM_API_HASH 已配入仓库 Actions Secrets，本次构建起为真登录包，不再是演示模式。
