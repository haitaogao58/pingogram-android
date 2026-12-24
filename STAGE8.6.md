# Stage 8.6 — 对话行恢复液态玻璃，对话列表页背景改纯色

本地无 Java/Android SDK：未编译、未真机验证，靠 CI + 真机验收。只改本地源码，未推送。

特皮 2026-12-24 19:38 纠正原话：我说的不是对话栏，而且对话栏后面的
也就是你说的那个极光背景，对话栏肯定要液态玻璃啊。

即 8.5 理解反了：要去掉的是对话栏后面的极光背景（渐变 + 半圆弧线），
对话栏本身必须保留液态玻璃。本版回退 8.5 的行/页签纯色，改为只把
主对话列表页的背景换成纯色。

## 背景层作用域（审计结论）

极光有三处来源，只动主对话列表页一处作用域：

- 全局壳（`PingogramApp`）：NavHost 后整屏极光/自定义壁纸 +
  `GlassBackdropBackground` 记录层，页内玻璃默认采样它。未动，
  设置、资料、联系人等其他页面壁纸/极光不变。
- 对话列表页根（`ChatListScreen`）：stage 4.7 起自绘不透明极光防
  切页签重影。本版主列表（`ChatListKind.Chats`）根改纯色
  `surface`（浅色纯白、暗色纯深，跟随主题），仍不透明，切页签
  不透旧页；归档页（同屏 `ChatListKind.Archive`）保留极光根。
- 列表录制层（`glassContentSource`）：文件夹栏、顶栏按钮、选择
  工具栏采样的列表录制自带极光底。主列表改为
  `glassBackdropSource + background(surface)`，录制底与行间隙
  都是纯色；归档保留 `glassContentSource`。
- 行采样：对话行默认采样全局壳记录的极光，只涂纯色可见背景行内
  仍会折射出粉蓝渐变。主列表新增页面级纯色 backdrop 记录层
  （整页 `surface`，与内容同原点）并通过 `LocalGlassBackdrop`
  提供给整页，行/页签玻璃折射的是纯色场景；归档仍用壳 backdrop。
- 内容 sheet：主列表 `ContentSheet` 颜色与 surround 改不透明
  `surface`，行间隙与页签外无极光透出；归档保留 0.10 薄纱。
- 双栏（`ChatsListDetail`）窗格间极光未动：列表窗格内是纯色，
  窗格外/详情侧仍是原背景。聊天内壁纸未动。

## 改动

回退 8.5（恢复液态玻璃，canonicalGlass 薄 tint、真折射、零描边）：

- `feature/chats/.../ui/ChatListItem.kt`：对话行/置顶分组行/选中
  打开行/不可点行去掉 `solidContainer`，恢复 `glassRow` 玻璃；
  `listItemColors` 静止态恢复默认色（玻璃面承载容器观感），
  分组 `surfaceContainer`、选中色不变。
- `ArchiveRow.kt`、`CommunityEntryRow.kt`、`LockedChatsRow.kt`：
  同款行恢复玻璃。
- `FolderTabs.kt`：页签壳恢复 `GlassTint.TopBar` + Half 折射玻璃
  胶囊，选中片恢复 `GlassTint.SelectedStrong` + Fallback 玻璃
  指示片。
- `EditFoldersButton.kt`：恢复玻璃圆钮（`GlassMaterialIconButton`）。
- `core/ui/.../glass/GlassMaterial.kt`：`solidContainer` 参数已无
  调用方，两个 `GlassMaterialListItem` 重载一并清理删除，恢复
  8.5 前签名与无条件玻璃行。

主对话列表页纯色背景：

- `feature/chats/.../ui/ChatListScreen.kt`：如上作用域审计——根
  纯色、页面级纯色 backdrop 记录 + 提供、sheet 不透明纯色、列表
  录制底纯色，全部以 `state.kind == ChatListKind.Chats` 为界；
  归档页行为与 8.4 一致。

悬浮底栏 canonical 液态玻璃未动（它采样导航内容录制，主列表上
折射纯色底 + 玻璃行）；气泡、顶栏、菜单、sheet 未动；未私加白边。

## 改动文件（8 + 本文件）

- `core/ui/.../glass/GlassMaterial.kt`（删除 solidContainer）
- `feature/chats/.../ui/ChatListItem.kt`（行恢复玻璃、静止色恢复）
- `feature/chats/.../ui/ArchiveRow.kt`（归档行恢复玻璃）
- `feature/chats/.../ui/CommunityEntryRow.kt`（社区行恢复玻璃）
- `feature/chats/.../ui/LockedChatsRow.kt`（锁定行恢复玻璃）
- `feature/chats/.../ui/FolderTabs.kt`（页签壳/选中片恢复玻璃）
- `feature/chats/.../ui/EditFoldersButton.kt`（编辑钮恢复玻璃）
- `feature/chats/.../ui/ChatListScreen.kt`（主列表纯色背景 + 纯色 backdrop）
- `STAGE8.6.md`（本文件）

## 回退点

回退 `ChatListScreen.kt` 到 8.5 版即恢复主列表极光背景（行仍是
玻璃，采样回到壳 backdrop）；回退其余 7 个文件到 8.5 版即恢复
8.5 纯色行。两部分互不依赖，可单独回退。

## 真机验收

1. 主对话列表：每行液态玻璃恢复（薄 tint、真折射、零描边），
   行后背景纯白，无粉蓝渐变、无半圆弧线，行间隙与页签外同纯白；
   置顶/归档入口/社区/锁定行同款玻璃。
2. 文件夹页签壳与选中片为玻璃胶囊，编辑钮为玻璃圆；页签滑动、
   长按菜单、角标正常。
3. 暗色模式：背景纯深色（surface），行玻璃观感与文字可读，
   无渐变透出。
4. 其他页面壁纸/极光不变：设置、资料、联系人、归档页、聊天内
   壁纸与 8.4 一致；自定义全局壁纸在主对话列表不显示、其他页
   照常。
5. 行滑动露出操作、长按菜单、多选/选中态、点头像进资料、切
   页签无重影、列表滚动流畅度不回归；悬浮底栏玻璃观感不变。
