# Stage 3.1（2026-12-21）

念海 stage3 真机反馈逐条：
1. 设置页方圆不一 → 全局统一圆角 `GlassRowShape`（20dp）：设置行/分段段/个人资料卡/编辑/二维码/玻璃参数面板同形，全部液态玻璃。
2. 文件夹标签栏压动态/归档叠字 → 修三重顶偏移（header 预留 + topInset + listPadding 重复加），文件夹条固定标题正下方，下拉随标题 morph 下移。
3. 通讯录 A/B/C 白条 → 去白底，字母+细线融入背景。
4. 全局参数一体 → 删除全部写死 refractionScale/edgeAlpha 例外；blur/饱和/高光/sheen/tintScale/色散只读同一份 GlassParams 滑杆（tint 语义 alpha 乘 tintScale 受滑杆控制）。
5. 所有组件玻璃 → Material 组件名保留、import 别名指向玻璃实现（GlassMaterial.kt / GlassMaterial2.kt）：Button 家族、IconButton 家族、FAB、Chip、Checkbox、Radio、Switch(miuix)、Slider（含 SliderState）、Card、ListItem/SegmentedListItem、TextField/Outlined/Secure、AlertDialog/BasicAlertDialog、Snackbar/SnackbarHost、TopAppBar/CenterAligned/TwoRows、ToggleButton、Badge、Plain/RichTooltip、DatePickerDialog、BottomSheet（stage3 中央）、DropdownMenuGroup/Menu（玻璃面板）。独立窗口（对话框/菜单/sheet/snackbar/tooltip）采样不到 activity backdrop，用半透明玻璃表面（sampleBackdrop=false，同参数滑杆驱动）兜底并在此标注；顶栏浮在 aurora 上真实采样。

核对表（审计口径，生产调用点）：主清单 1194 处，stage3.1 前已玻璃 1045、剩余 149（AlertDialog 50 / Snackbar 43 / TopAppBar 34 / Dropdown ~13 / Basic+Secure TextField 9）；本版逐类中央收口后剩余 0（独立窗口为半透明玻璃兜底，见上）。清单外 ToggleButton 17、Badge、Tooltip、DatePicker 一并玻璃化。零调用类（ElevatedButton/RangeSlider/SearchBar/SegmentedButton 等）无处理需求。

双仓同步：私有仓 haitaogao58/liquid-glass-telegram 为主，同步回旧 fork；私有仓 CI 只跑 debug apk。
