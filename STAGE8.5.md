# Stage 8.5 — 对话列表行纯色底（去渐变半圆图层）

本地无 Java/Android SDK：未编译、未真机验证，靠 CI + 真机验收。只改本地源码，未推送。

特皮 2026-12-24 19:21 原话：对啦muse，这个组件下面的图层，看看能不能
去了，直接设置成纯色的，就是后面有半圆了吗还有渐变给这一层图去了，
直接留张白底。

## 图层来源（审计结论）

截图里每行粉蓝渐变 + 半圆弧线不是行自带的装饰图，而是极光壁纸
（aurora backdrop，粉蓝渐变 + 弧线）透过行面显示：

- 对话行走 `GlassMaterialListItem` 的 `glassRow`：`GlassTint.ChatRow`
  只是 `surface` alpha 0.16 的薄 tint（stage 4.4 特意调薄让极光透出），
  加 `GlassSampling.Half` 真折射采样极光背景层，极光即是行身。
- 文件夹页签壳是 `GlassTint.TopBar`（surface alpha 0.35）Half 折射，
  选中片是 `SelectedStrong` Fallback 玻璃，编辑按钮是玻璃圆钮，
  同样透出/采样极光。
- 行间隙与页签外仍是极光背景本身，本版按规格只动行与页签组件，
  不动全局壁纸与悬浮底栏。

## 改动

- `core/ui/.../glass/GlassMaterial.kt`：`GlassMaterialListItem` 两个
  重载（可点/不可点）新增 opt-in 参数 `solidContainer`（默认 false，
  其他所有调用点零变化）。为 true 时完全不走玻璃：不采样背景、无
  tint 纱、无高光边，只以行圆角裁剪并用调用方给的不透明容器色
  （Material ListItem 自身绘制，容器色动画保留）。
- `feature/chats/.../ui/ChatListItem.kt`：对话行（含置顶分组行、
  选中/打开行、不可点行）启用 `solidContainer`；`listItemColors`
  静止态由透明改为不透明 `surface`（浅色纯白底、暗色纯深底，
  跟随主题），置顶分组 `surfaceContainer`、选中/打开
  `selectedContainerColor` 本就是不透明纯色，一并生效。行圆角
  （GlassRowShape 20dp）、内边距、排版、滑动/长按/选择逻辑不变。
- 同款行一并纯色：`ArchiveRow.kt`（归档行）、`CommunityEntryRow.kt`
  （社区入口行）、`LockedChatsRow.kt`（锁定对话行）启用
  `solidContainer`，菜单打开态走选中纯色容器。
- `feature/chats/.../ui/FolderTabs.kt`：文件夹页签壳由 TopBar 玻璃
  改纯色 `surface` 胶囊，选中片由 SelectedStrong 玻璃改纯色
  `secondaryContainer` 胶囊；未选中片本就透明、直接落在纯色壳上。
  页签滑动、长按菜单、角标、选中动画不变。
- `feature/chats/.../ui/EditFoldersButton.kt`：页签壳内的编辑按钮由
  玻璃圆钮改普通 Material 图标钮（40dp，无容器），不在纯色壳上
  留一块采样极光的玻璃。

取舍：按特皮规格纯色优先，对话行与文件夹页签不再保留液态玻璃
折射/薄 tint；悬浮底栏 canonical 液态玻璃、气泡、顶栏、菜单、
sheet 等其他组件全部未动。行间隙透出的极光背景仍在（那是全局
壁纸层，不是行组件的图层）；若要整页纯白需另动背景层，本版没做。

## 改动文件（7 + 本文件）

- `core/ui/.../glass/GlassMaterial.kt`（solidContainer opt-in）
- `feature/chats/.../ui/ChatListItem.kt`（对话/置顶行纯色、静止色不透明）
- `feature/chats/.../ui/ArchiveRow.kt`（归档行纯色）
- `feature/chats/.../ui/CommunityEntryRow.kt`（社区行纯色）
- `feature/chats/.../ui/LockedChatsRow.kt`（锁定行纯色）
- `feature/chats/.../ui/FolderTabs.kt`（页签壳/选中片纯色）
- `feature/chats/.../ui/EditFoldersButton.kt`（普通图标钮）
- `STAGE8.5.md`（本文件）

## 回退点

回退上述 7 个文件到 8.4 版即恢复行/页签玻璃；`solidContainer`
默认 false，单独回退 feature/chats 文件、保留 core 参数也无副作用。

## 真机验收

1. 对话列表每行纯白底，无粉蓝渐变、无半圆弧线透出；置顶行、
   归档行、社区行、锁定行同款纯色。
2. 文件夹页签壳纯白、选中片纯色 secondaryContainer、编辑按钮
   无玻璃圆；页签切换/长按菜单/角标正常。
3. 暗色模式行与页签为纯深色底（surface），无渐变透出，文字可读。
4. 选中/多选/打开态、滑动露出操作、长按菜单、点头像进资料、
   列表滚动流畅度不回归（纯色行不再逐行采样，滚动只应更轻）。
5. 悬浮底栏液态玻璃观感不变；气泡、顶栏、菜单玻璃不变。
