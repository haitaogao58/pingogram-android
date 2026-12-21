# Stage 3.2（2026-12-21）性能优化

念海原话：「优化应用，现在禁用，有时候点聊天，然后再返回会有点卡，设置里面到不了，120帧总是有点卡卡的。还有别的界面，看看能不能优化就是有卡卡的地方也优化」。

## 卡顿根因（排查结论）
1. 日常包是 debuggable + 未混淆的 debug 构建，还带 LeakCanary：Compose 在 ART 上大量解释/JIT 执行，120Hz（8.3ms/帧）根本喂不满——整体卡的第一大头。
2. 每帧多层全屏 backdrop 记录：全局 content 记录 + background 记录 + 每屏 screen 记录 + 列表 list 记录，对话/通讯录一屏 4 次全屏离屏渲染；进聊天后底栏已隐藏，全局 content 记录还在跑，点进/返回转场双屏叠加更卡。
3. aurora 是 10 个全屏径向渐变，每层记录里重画一遍，约 30 次全屏渐变填充/帧。
4. 设置页每行全宽 drawBackdrop lens（AGSL 折射 + 40dp padding 扩边），Column+verticalScroll 全部行常驻组合，滚动时几十个 lens 着色器 + 整屏记录重录——设置滑动卡、到不了底。
5. GlassSettings.params 在 composition 阶段被每个玻璃组件读：拖滑杆全树重组（1194 调用点）；按压弹簧 spec 同理。自定义背景图被每个 glassContentSource 重复全分辨率解码（4+ 份）。

## 优化（观感/滑杆一体不变，取舍标注）
- debug 构建改非 debuggable（同包名/同签名，覆盖安装不变），移除 LeakCanary。R8 混淆试过：CI 45 分钟超时被取消，混淆留给正式 release；帧率收益主要来自非 debuggable 的 ART AOT + baseline profile。
- aurora 光栅化缓存为位图（drawWithCache，尺寸/主题/强度变化才重建），每帧只 blit；参数改在 draw 阶段读，拖滑杆只失效绘制不重组。
- 记录层合并：对话/通讯录顶栏改采列表记录（去掉 screen 整屏记录）；设置页去掉整屏记录（顶栏玻璃采 aurora 背景）；全局 content 记录只在悬浮底栏可显示时跑，进聊天停录。
- 按压/指示器弹簧 spec 不再在 composition 读 bounce（按压时读 / withoutReadObservation）。
- 自定义背景共享一份解码缓存。
- 性能取舍（已标注）：设置行/列表行 glassRow、Surface 卡片、Loading/进度条底托改 sampleBackdrop=false 半透明玻璃（tint×tintScale+sheen+高光边，同滑杆），不再逐行真折射；真折射保留给悬浮层（底栏/顶栏/文件夹条/搜索框/聊天顶栏输入栏）。行身后本是平色 aurora，折射本就不可见。
- 口径外收口（stage3.1 复查）：Surface 98（玻璃83/排除15/剩余0）、LoadingIndicator 61、LinearWavyProgressIndicator 36、Tab 1、HorizontalDivider 12 全部玻璃化，见 GLASS_AUDIT.md。

预期：debug 包流畅度接近 release；滚动/转场每帧全屏离屏遍数约减半以上。真机 120Hz 验收为准，不宣称达标。
