# Stage 5.8 — 菜单白方块/四角阴影 + 顶栏折射 + 全仓假玻璃遍历

用户反馈：对话顶栏菜单（在对话中搜索/频道信息/退出频道）中间有白色
方块内层、四角阴影丑、整体不是液态玻璃；顶栏信息胶囊与返回/铃铛/
菜单圆钮扁平无折射；要求遍历源码哪些 UI 还是扁平的、假态的液态
玻璃，一口气全改完。

## 菜单白方块与四角阴影（根因）

- 白色方块：`MenuDefaults.itemColors()` 默认 containerColor 是不透明
  浅色，菜单项连排拼成一块内缩的白色矩形（4.5 只修了账号菜单一处）。
  全仓 58 处 `DropdownMenuItem` 统一
  `itemColors(...).copy(containerColor = Transparent,
  disabledContainerColor = Transparent)`，菜单项直接坐在玻璃上。
- 四角阴影：`DropdownMenuGroup` 默认 tonal/shadow elevation 的阴影按
  groupShape 投，玻璃层却画 RoundedCornerShape(24)——两形状圆角不
  一致，阴影在四角探出。全仓 46 处 group 统一
  `tonalElevation = 0.dp, shadowElevation = 0.dp`，玻璃 shape 改为
  同一 `MenuDefaults.groupShape(...).shape`，单层同形。非 group 的
  `DropdownMenu`（发送选项/保存菜单/AI 语言/下载清理）同样
  shadowElevation 归零。
- 菜单本体仍是 5.5 模态快照玻璃（独立窗口采不到记录层，壁纸模糊
  快照 + canonical tint/sheen/rim），无白块无杂影后即单层液态玻璃。
  长按消息菜单在窗内 overlay，本就是 Half 真折射，一并去阴影/白块。

## 对话顶栏胶囊与圆钮

胶囊/圆钮本就是 chatGlass/ChatGlassIconButton Half，但采样的
screenBackdrop 顶部是 `ConversationBarBackdrop` 的模糊+水洗壁纸——
折射预模糊的洗色看不见，读作扁平 tint。改为锐利、无水洗壁纸垫在
顶栏后（与消息区同一张壁纸无缝），公式图案在胶囊与圆钮边缘弯折。
搜索栏、会话页签同 provider 一并受益。

## 全仓遍历清单（Fallback / 扁平 / 假玻璃）

### 包装层默认档升级（窗内 Half，模态由 glassBody 强制 Fallback）

- `GlassMaterialListItem` 四重载默认 Row+Fallback → Half；
  SegmentedListItem 本已 ChatRow+Half。
- `GlassMaterialCard` 两重载 Fallback → Half。
- chip（Assist/Suggestion/Filter/Input）Fallback → Half。
- `GlassMaterialToggleButton` Fallback → Half（文件夹标签等）。
- `GlassMaterialSurface`（glassSurface）Fallback → Half。
- Snackbar/SnackbarHost Fallback → Half（窗内浮层采内容 backdrop）。
- 按钮/图标按钮/FAB/文本框/topBarGlass 本已 Half。

### 逐处升级

- 代理应用选择器行 Fallback → Half（图标占位/勾选圆盘保留，见下）。
- 代理日志盒 Fallback → Half。
- 搜索页选中页签胶囊 Fallback → Half。
- 聊天内扁平 bar 改 canonicalGlass Panel+Half：语音聊天条、关键词
  匹配条、听读条、定时消息条、翻译条。
- Bot 介绍卡、秘密聊天介绍卡扁平 surfaceContainerHighest →
  canonicalGlass Card+Half。
- Composer 展开面板扁平 surface → canonicalGlass Panel+Half（上圆角）。
- 故事发布底栏扁平 surface → canonicalGlass Panel+Half。
- 资料颜色预览卡扁平 surface → canonicalGlass Card+Half。
- 通讯录分组字母头扁平 surface 底 → 去底，字直接坐在壁纸上。
- 双栏间隙/资料 supporting pane 的 surfaceContainer 平色 →
  glassAuroraBackground（全场景壁纸/极光透出）。
- RoundMenuButton 的 PlainTooltip 是唯一未走玻璃别名的 tooltip，
  改 GlassMaterialPlainTooltip。

### 保留 Fallback / 扁平及理由（逐类）

- 菜单/sheet/dialog/date-picker/rich-tooltip 本体：独立窗口，
  5.5 模态快照玻璃（壁纸模糊快照为本体），非假玻璃。
- sheet/dialog 内部组件（转发/附件/反应选择/投票/分享/书签/
  消息操作 sheet、确认/删除对话框按钮、ComposerField sheet 态）：
  LocalGlassModalSurface 标记内强制 Fallback，坐在快照玻璃上；
  强采样会错位挖洞。
- 双透镜防彩虹接缝：文件夹选中 chip（外壳已 Half）、气泡内
  BlockCard 引用/预览卡（气泡已 Half）、工具栏图标钮（pill 已
  折射，钮身 Transparent）、代理勾选圆盘/图标占位（行已 Half）。
- 小型指示件：checkbox/radio/slider thumb/loading disc/progress
  pill/badge——小圆盘坐在玻璃面上，采样无可见收益且边缘起毛；
  本体仍 canonical tint/sheen/rim。
- 媒体查看器工具栏（MediaToolbar）：压在照片上、无内容记录层可采，
  TopBar tint 半透明照片透出；真采样需记录媒体层，留待后续。
- 媒体/头像/贴纸占位、缩略图底、scrim、徽标、图表色点、QR 码、
  壁纸预览本身、桌面小部件（RemoteViews 无玻璃管线）、预览/测试
  Surface 壳、透明壳（Surface color=Transparent）：非 UI 容器或
  内容本身，保留。
- 通话/群通话/故事页背景平色：场景背景本身（视频/照片的底），
  其上控件已玻璃；页面根已 glassAuroraBackground。
- ContentSheet sheet/surround 纱：壁纸之上的可读性纱层，非容器，
  alpha 已按壁纸有无分档。

## 验收

- 顶栏菜单/长按消息/列表长按/设置等任意菜单：单层玻璃、无白色
  方块内层、无四角阴影、菜单项坐在玻璃上、危险项红字保留。
- 对话顶栏胶囊与返回/铃铛/菜单圆钮边缘折射壁纸图案，色散调大
  出彩虹、调小消失；滚动消息时顶栏采样跟随。
- 设置/资料/搜索等页的卡片、chip、列表行、toggle、snackbar
  边缘折射壁纸；sheet/dialog 内不挖洞不错位。
- 聊天内五条 bar、Bot/秘密介绍卡、composer 面板为玻璃；
  双栏间隙透壁纸。
- 性能：Half 只采可见面，与对话行同档；120Hz 待真机，掉帧退路
  收窄采样 padding，不回退扁平。

本地无 Java 未编译靠 CI；括号平衡与 import 已静态核对（存量重复
import 与字符串内括号为既有）。改动约 60 文件：44 个菜单文件 +
包装层 3 + 顶栏壁纸 + 逐处升级约 15。
