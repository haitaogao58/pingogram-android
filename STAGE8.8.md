# Stage 8.8 — 对话页有全局壁纸显示壁纸，无壁纸纯色

本地无 Java/Android SDK：未编译、未真机验证，靠 CI + 真机验收。只改本地源码，未推送。

特皮 2026-12-24 20:23–20:24 反馈：还是死掉的状态呢；可是我设置了
全局壁纸了呀。8.6 把主对话列表页一律改纯色底，玻璃采样纯白折射
不出东西，行面发死；且他设了全局壁纸，通讯录页正常显示、玻璃活，
对话页却被纯色盖掉。本版把 8.6 的纯色改为条件分支。

## 壁纸判定来源

- 全局壁纸 = `GlassSettings.backgroundUri`（`core/ui` LiquidGlass.kt，
  持久化键 `background_uri`，null = 未设、走默认极光）。它本身是
  `mutableStateOf`，在组合里读取，设置/取消壁纸即触发本页重组，
  无需重启或切页。
- `glassAuroraBackground()` 内部：`backgroundUri` 非空时画自定义
  壁纸图（`rememberCustomBackground` + `drawCustomBackground`，
  暗色按既有规则压暗），为空时画默认极光渐变+弧线。通讯录页、
  归档页走的正是这条路。
- 全局壳（`PingogramApp`）的 `GlassBackdropBackground` 记录层同样
  画自定义壁纸，并经 `LocalGlassBackdrop` 提供给页内玻璃采样；
  8.6 主列表是靠自备纯色 backdrop 覆盖掉它才发死的。

## 改动

只改 `feature/chats/.../ui/ChatListScreen.kt` 一处文件（+ 本文件）：

- `ChatListScreen` 与 `ChatListBody` 两处 `solidPage` 条件由
  `kind == Chats` 改为 `kind == Chats && GlassSettings.backgroundUri == null`，
  新增 `GlassSettings` import，相关注释更新为 8.6/8.8 口径。
- 有全局壁纸时主列表与归档/通讯录同款：页根
  `glassAuroraBackground()` 显示壁纸（不透明，切页签不透旧页），
  不再自备纯色 backdrop，行/置顶/归档入口/社区/锁定行采样全局壳
  记录的壁纸 backdrop 真折射；`ContentSheet` 回到 0.10 薄纱 +
  透明 surround，行间隙透壁纸；列表录制层回到
  `glassContentSource`（壁纸画进录制），文件夹页签壳/选中片、
  编辑钮、顶栏按钮、选择工具栏采样带壁纸的列表录制，玻璃活。
- 无全局壁纸时与 8.6 完全一致：纯色 `surface` 根（浅白/暗深）+
  页面级纯色 backdrop + 不透明 sheet + 纯色录制底，无默认极光
  渐变半圆。
- 归档页、其他页面、聊天内壁纸、悬浮底栏 canonical 玻璃未动；
  未私加白边，行 tint/折射参数未动。

## 回退点

回退 `ChatListScreen.kt` 到 8.6 版即恢复主列表一律纯色（有壁纸也
不显示）；本版无其他文件改动，单独回退无依赖。

## 真机验收

1. 已设全局壁纸进对话页：背景显示该壁纸（同通讯录页），对话行/
   文件夹页签/编辑钮液态玻璃折射壁纸、观感活，不再纯白发死；
   行间隙透壁纸，切页签无重影。
2. 取消全局壁纸回对话页：背景纯白（浅色）/纯深（暗色），无极光
   渐变、无半圆弧线，行玻璃采样纯色（同 8.6）。
3. 在设置里换一张全局壁纸再回对话页：新壁纸立即生效，行折射
   跟随新图；暗色下壁纸压暗程度与通讯录页一致、文字可读。
4. 归档页、通讯录、设置、资料、聊天内壁纸与 8.7 一致；行滑动/
   长按菜单/多选/点头像进资料/列表滚动流畅度不回归；悬浮底栏
   玻璃观感不变。
