# Stage 4.3 — 对话行液态玻璃、文件夹标签可读、点击进入不卡

用户真机录屏（Stage 4.2）反馈：「你自己看看，有什么问题；然后对话列表的
每个对话都要是液态玻璃的效果呀，像悬浮底栏一样」。追加：「点击对话，
或者设置中的选项亦或者别的组件之类的，点击的时候会卡一瞬，然后才进入
界面，感觉是动画卡了，然后返回的时候动画是正常的，很流畅」。

底栏转场/切页签时的涂抹拉丝经用户澄清是他把玻璃参数（折射/模糊）调高
后的效果，不是 bug，本版不改底栏采样与 canonical 参数。

## 录屏问题与根因

1. **对话行发白扁平、没有液态玻璃**：`glassRow()` 是 Fallback 档
   （stage 3.2 性能分级，行不采样），tint `GlassTint.Row` 为 surface
   0.38 白纱；行下还有 ContentSheet 0.52 白纱；极光又被画了两遍
   （app shell 一遍、ChatListScreen 一遍）。三层白纱叠加，行就是发白
   扁平卡片，文字低对比。
2. **文件夹标签发白低对比**：文件夹壳用底栏的 Surface tint
   （surfaceContainerHigh 0.05）采样发白的行，壳近乎隐形；未选中标签
   文字 onSurfaceVariant，选中 chip 的 Selected 0.32 薰衣草在白壳上
   发飘。
3. **代理页底部大团模糊色块**：代理占位页自己又画了一遍极光，与 app
   shell 的极光叠加，底部 mint/violet 光晕翻倍；用户背景强度调高时
   更明显。占位页的装饰色团本身保留。
4. **极光采样顺序**（今早已向用户提出的待修项，随本版修）：
   PingogramApp 内容盒是 `.glassAuroraBackground().glassBackdropSource()`
   ——极光在内容记录层外，底栏折射采不到极光，空旷区域发白。
   glassContentSource 在 4.2b 已修为记录层在外、极光在内，唯独此处未动。
5. **点击进入卡一瞬、返回流畅**：进入侧同步重活，返回侧没有。
   - 聊天 cover：`ChatOverList.open()` 故意等两帧（stage 3.5 防进度
     跳跃）才启动滑入，点击后画面静止两帧加聊天首次组装，读作卡顿；
     返回不等帧，立即滑出。
   - 每页极光位图：`cachedAuroraBackground` 的缓存 holder 是每处
     composition 一份，每个 push 目的地（聊天页、设置子页……）首帧都
     要把十层全屏径向渐变栅格化成一张新位图，正好吃掉转场首帧。
   - 设置子页正文是 verticalScroll Column，首帧组装并测量全部行
     （折叠线以下也在内），与转场首帧同帧阻塞。
   - Half 档 shader 变体未预热（warmup 只暖 Full），首次进入带
     Half 面的页面要编译 downscale 变体。

## 改动

### 对话行液态玻璃（像悬浮底栏）

- `GlassMaterialListItem` 新增 `glassTint`/`glassSampling` 参数（默认
  Row/Fallback，其余调用点不变）；`glassRow(tint, sampling)` 透传。
- 对话行、归档行、社区行、锁定行显式 `GlassSampling.Half` 真折射。
  采样源是 app 级 backgroundBackdrop（静态极光记录），不是行所在的
  listBackdrop/contentBackdrop 记录层，不自采样、不涂抹；滚动时行
  位置变、采样偏移在 draw 阶段跟随，极光静止无鬼影残影。
- 新 tint 角色 `GlassTint.ChatRow`（surface 0.24）：真采样后极光是
  行的本体，tint 只抬文字对比，比 Fallback 的 Row 0.38 薄；
  选中/打开行用底栏指示器的 Selected 角色。
- 聊天列表 ContentSheet 白纱 0.52 → 0.28，行间隙透出极光；
  ChatListScreen 不再重复画极光，可见场景与采样场景同为单层极光。
- 性能：Half 每轴半分辨率（downscaleFactor=2），禁止每行 Full；
  行采样区含 40dp 扩展，约 9 行可见。120Hz 滚动帧率需真机确认，
  这是本版最大风险（见下）。

### 极光顺序

- PingogramApp 内容盒改为记录层在外、极光在内，底栏能采到极光。
  注意：用户玻璃参数调高时，底栏折射内容多了极光层，观感会比
  4.2 更饱和/更弯，这是修顺序的预期变化，不是参数被改。

### 文件夹标签

- 壳 tint Surface（0.05）→ TopBar（surface 0.35）压住身后行文字；
  选中 chip Selected（0.32）→ SelectedStrong（0.55）；
  未选中标签文字 onSurfaceVariant → onSurface。无描边，轮廓仍靠
  折射 + rim + 底部 shade。

### 代理页

- 去掉占位页重复的极光层，只剩 app shell 一层；装饰色团保留。
  背景强度调高时底部光晕仍会强，那是参数本身，本版不改。

### 点击进入不卡

- 聊天 cover 等帧两帧 → 一帧：组装落在等待帧，滑入下一帧启动，
  点击后不再有两帧静止。
- 极光位图缓存改进程级共享：push 目的地直接 blit 已栅格化的
  位图，不再首帧栅格化十层全屏渐变。
- 设置正文延后一帧组装：scaffold/顶栏/极光先滑入，正文在页面
  已动起来后组装（设置首页首帧也会空一帧，换取所有设置子页
  进入不卡）。
- Shader warmup 增加 Half 档 chip，downscale 变体提前编译。
- 未动：动画曲线/时长（不靠缩短动画掩盖）、底栏 canonical、
  backdrop 记录复用关系（记录层本就常开于转场期）。

## 验收点

- 对话列表每一行（对话/归档/社区/锁定）都是液态玻璃：边缘折射
  极光、行间隙透出极光，与底栏并排看同一材质；选中行 tint 更深。
- 列表快速滚动 120Hz 不掉帧、无鬼影/残影，行玻璃跟随滚动。
- 文件夹标签壳轮廓可见，未选中/选中文字都可读。
- 代理页底部不再有翻倍的大团色块（参数调高时光晕强弱随参数）。
- 连点多个对话、设置选项、其他组件进入无顿挫；返回保持流畅。
- 底栏在空旷区域能折射到极光（高参数下观感变化属预期）。

## 风险

- 本地无 Java 未编译，靠 CI；`return@SettingsBody` 标签、新增
  参数透传需 CI 确认。
- 每行 Half 真采样是滚动性能最大变量：采样区含 40dp 扩展、
  色散随用户参数。若真机滚动掉帧，退路是行采样 padding 收窄或
  滚动中降档，不回退到 Fallback 扁平卡片。
- 行玻璃被记录进 listBackdrop/contentBackdrop，文件夹壳与底栏
  再采样行时是双层折射，真机看是否自然。
- ChatRow tint 0.24 在深色主题/强极光下预览文字对比度需真机看。
- 设置正文延后一帧：进入时正文晚一帧出现，页面已在滑动中，
  应不可察；若察觉闪空，再议骨架占位。
- 通讯录行仍是 Fallback 扁平（录屏中同样发白），本版按用户原话
  只做对话列表；要同待遇再扩。
