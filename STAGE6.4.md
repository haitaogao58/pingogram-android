# Stage 6.4 — 用户测试 5 条

1. **设置二级页底栏卡一下后消失**：底栏隐藏动画由 `LaunchedEffect` 启动，比转场晚一帧，底栏悬在滑入的二级页上停一拍才滑走。改 `SideEffect` 同帧启动（PingogramNavigationBar），并随滑动淡出，不再硬边压在新页上；返回仍 pop 时钟升起。
2. **群组置顶栏完全透明无法调节**：置顶条用底栏 pill 的 Surface tint（alpha 0.05），忙壁纸上等于全透。新增 `GlassTint.PinnedBar` + 参数 `pinnedBarOpacity`（默认 0.42，0–0.85，持久化 `gp_pinned_opacity`），设置→液态玻璃新增「置顶栏底色」滑杆；Half 真折射保留。
3. **通讯录滑回重叠**：MorphTabHeader 副标题（「x人在Telegram上」）在展开位原地淡入，body sheet 还没让开，压在 sheet 色块上。副标题改随 reveal 上行（translationY 跟展开距离），且只在下拉后段淡入；Chats 同受益。
4. **收藏夹筛选圆角+气泡并存**：SavedTabs 页签 modifier chatGlass（connected 圆角矩形）叠 ToggleButton 包装层自带气泡胶囊，双形状。去掉 modifier 玻璃，只留包装层一层，与共享媒体页签同款。
5. **共享媒体选中项深色难辨**：ToggleButton 包装层选中 tint Selected alpha 0.32，纯黑/默认深色下几乎看不见。改 SelectedStrong 0.55，选中文字显式 onSecondaryContainer；全仓 ToggleButton 页签同受益。

验收：设置点二级页底栏与转场同步平滑隐藏、返回升起；置顶条默认可读、滑杆调底色实时生效、边缘仍折射；通讯录下拉/滑回副标题不压色块；收藏夹筛选单层胶囊；深色下共享媒体选中页签一眼可辨。
