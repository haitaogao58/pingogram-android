# Stage 4.5：真机登录后截图修复

用户真机登录成功（真实账号）后截图反馈三项，逐项修。对话行玻璃与极光背景已可见，保持；底栏 canonical 不动。

## 1. 顶栏与状态栏重叠

根因：自定义 morph header（`MorphTabHeader`）不像 Material 的 TwoRowsTopAppBar 那样自带 window insets，Scaffold 的 topBar 槽也不给 insets；演示横幅在时被顶下去没暴露，真登录后 dense 行（大标题/搜索/编辑/头像）直接压在状态栏图标上。

修：`MorphTabHeader` 外层加 `statusBarsPadding()`（对话/通讯录/设置三个 tab 共用，一处全修）；对话页 PullRevealRow、通讯录 ContactActionGroup 两个 overlay 的 translationY 同步加上状态栏高度，下拉展开/收起全程不重叠。

## 2. 文件夹条彩虹 X、白字、标签被遮

- 彩虹 X：文件夹外壳 Half 真折射，选中 chip 又 Half 采样同一记录层，双层透镜在 chip 接缝处色散叠加成 X 形伪影。选中 chip 改 Fallback（tint+rim），折射只由外壳一层承担。
- 「常用」白字：`GlassMaterialToggleButton` 包装层吞掉了调用方传入的 colors/shapes/interactionSource，标签落在 Material 默认内容色上，浅底白字。包装层改为转发调用方 colors（容器强制透明，玻璃 pill 仍是唯一 tint）、shapes、interactionSource。
- Personal 被筛选钮遮挡：标签滚动区 `weight(1f, fill = false)` 不收缩、滑到编辑按钮底下。改 `weight(1f)`，滚动视口在按钮旁收缩，标签可滚出不被盖。

## 3. 添加账号白矩形

账号菜单 `DropdownMenuItem` 自带不透明容器色，在玻璃菜单组里露出白色矩形。两个菜单项（切换账号、添加账号）colors 改为 containerColor/disabledContainerColor 透明，玻璃组是唯一表面，与 canonicalGlass 同形。

## 验收

- 三个 tab 静止与下拉展开时，标题和按钮都不进状态栏区域。
- 文件夹条无彩虹 X，未选中标签深色可读，Personal 等长标签不被筛选钮遮挡、可横滚。
- 设置账号菜单无白矩形，图标文字直接在玻璃上。
- 对话行玻璃、极光背景、底栏观感不变。

## 风险

本地无 Java 未编译靠 CI：`ToggleButtonColors.copy`、`MenuItemColors.copy(containerColor=)`、`ToggleButtonDefaults.shapesFor` 按 material3 1.5 API 核对。header 高度增加状态栏一份，body innerPadding 随之调整，真机看标题与列表间距是否如常。
