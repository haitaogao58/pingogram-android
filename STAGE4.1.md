# Stage 4.1 动效柔化 + 工具栏玻璃化 + 组件精修（2026-12-22）

念海真机反馈（stage4.0 Debug 版录屏）：「动画太生硬了」「长按选中下面的
编辑分享之类的有一层遮罩也就是没有液态玻璃的效果」；贴纸与表情设置页
截图：「把组件都优化一遍，就比如这个原型不光滑，边缘有点粗糙」
（未选中单选钮发白彩虹毛边、开关行文字重影、卡片边缘高光偏硬）。

## 一、动效定版（4.1b，姐妹团参数共识）

念海追加要求：「动效问问你的小姐妹们，怎么做才不会显得很廉价，
然后动画还要流畅，连贯」。GPT/Gemini/DeepSeek 三家共识：廉价主因
是线性 260ms + 旧页静止 + 底栏单独线性；深度靠旧页视差 + 暗幕 +
新页左缘阴影，整页禁 fade/scale，常规转场 0 圆角、圆角只给预测
返回，底栏/键盘/预测返回同一进度源。参数取推荐组合定版，
stage4.0 的一页一层、整页一体、背景前景同层架构全部保留。

- **曲线与时长**（`PageMotion.kt` 单点 token）：CubicBezier
  **(0.32, 0.72, 0, 1)** iOS 家族，进退同曲线不镜像（镜像正是
  弹簧时代忽快忽慢的来源）；**push 320ms / pop 280ms**，离开比
  到达略快。替换 4.1 初版的 (0.35, 0.1, 0.3, 1)/320 同值。
- **旧页视差 + 暗幕**：push 时旧页向左平移 **-25% 宽**，其上黑
  暗幕 alpha **0 → 0.10**；pop 时旧页回正、暗幕消退。无 scale
  （文字发糊读作掉分辨率）、无常规圆角。
  - 主路径 chat cover（CoveringPanes，自有 progress）做满：
    视差、暗幕、新页左缘阴影（12dp、alpha 0.10）、预测返回
    seek 时圆角 0 → 20dp 随 progress（提交后保持到滑出结束，
    不中途 snap 回直角），全部读同一 progress、draw 阶段完成。
  - NavHost 路径做视差（pageExit 滑到 -25%、pagePopEnter 从
    -25% 回正）；暗幕与左缘影需要实时 progress，NavHost 公开
    API 不暴露，未 hack 内部 API，设置/话题等二级页暂只有
    视差、无暗幕，深度感弱于点对话主路径。
- **底栏同 progress**：隐藏走 push 时钟、返回走 pop 时钟，与
  页面同曲线同时长同帧；chat cover 退出时底栏吃 cover 的
  way-out progress（手指 seek、提交、按键返回同一分数），
  不再等 cover 滑完才自己起一个动画。底栏 canonical 观感不动。
- **微交互对齐**：按钮/图标钮按压压扁量收敛到
  scaleX 1.03 / scaleY 0.97（原 1.045/0.965 与图标钮 1.12 鼓包
  偏廉价）；三处选中工具栏改局部弹簧 spring(0.82, 380) 上升
  24dp + 短 fade（160/120ms），composer 淡出走页面曲线 200ms。
  列表 stagger 已有 placement 弹簧且合规，未新增。
- **转场期保帧**：backdrop 记录在转场期保持（stage4.0 已做，
  不在转场首帧开关记录成本）；旧页无尽动画转场期暂停（已有）；
  4.1 组件精修多处关采样。色散只剩底栏 canonical，按守则不动。
  新增成本仅一层全屏暗幕矩形与旧页 layer 平移，均为 draw 阶段。

## 二、工具栏玻璃化（四处 HorizontalFloatingToolbar）

根因：容器是 vibrant/standard 不透明色，从未玻璃化（审计残留），
读作一层薰衣草遮罩。新增共享组件 `core/ui/glass/GlassToolbar.kt`：
`glassToolbarPill`（canonical 薄 tint、真折射、高光边、sheen）+
`GlassToolbarIconButton`（图标直接坐在玻璃上，不再叠扁平圆底，
48dp 触摸目标、按压液滴形变保留）。Material 工具栏只负责排版，
容器透明。

- 对话列表 SelectionToolbar：采样源修正——SelectionToolbarHost 原在
  listBackdrop provider 之外，现包上
  `CompositionLocalProvider(LocalGlassBackdrop provides listBackdrop)`，
  与文件夹条同源，折射身后聊天行。删除图标改 error 色。
- 聊天 MessageSelectionToolbar：本已采样 screenBackdrop，但 tint 是
  primaryContainer 0.32 读作薰衣草遮罩、每钮一颗玻璃圆；现 canonical
  薄 tint + 图标去圆底，删除 error 色，Save 菜单钮同改。
- 下载 DownloadsSelectionToolbar：采样页面 in-page 背景 backdrop
  （与该页其它玻璃同源），删除类动作保留 error 色。
- 媒体 ViewerToolbar：身后是照片、不是记录层，采不到真内容；
  半透明玻璃兜底（surface 0.35 tint，照片透得出来）+ 同款高光边，
  绝不不透明。无障碍 label/tooltip/pending 语义不变。

## 三、组件精修（边缘光滑、文字干净）

- **高光边重绘**（drawGlassHighlight）：所有描边内收半个线宽，
  不再被 clip 切掉外半边成硬锯齿线；白 rim 1.5dp 全强渐变 →
  1.25dp 柔和渐变（0.8/0.22/0.5），轮廓边与底部柔影同步减淡。
  底栏 canonical 例外：edgeAlpha=0 时 rim 参数与原版逐字一致，
  底栏药丸与指示器显式传 0，观感不动。
- **页内轮廓边恢复**：IN_PAGE_EDGE_ALPHA 0 → 0.6。此前为 0，
  页内玻璃只剩硬白线，浅色背景上发白糊边；现 outline 柔边给
  清晰但不粗糙的轮廓。
- **单选/复选**：24dp 小控件此前真采样，28dp lens 折射量比控件
  还大，边缘彩虹毛边、未选中发白糊成一团。现关采样走兜底玻璃 +
  2dp 光滑圆环（未选中 outline 0.75、选中 primary），选中圆点改
  实心 primary、复选勾改矢量图标（原为「✓」文字）。
- **开关行文字重影**：设置行（SettingsListItem/Segment/PageItem/
  SwitchItem）此前全宽真采样 aurora + 全强 sheen 带压在文字后，
  字形读作浮雕重影。现关采样走兜底玻璃（tint/sheen/rim 同滑杆，
  性能分级不回退），sheen 顶带同步减至 0.65 倍。miuix
  SwitchPreference 本体不动。
- **同类小面关采样**：芯片、ToggleButton、滑杆轨道/拇指、卡片
  （Card 两重载）——小面 lens 折射必毛边，大文本面采样必糊字；
  兜底玻璃保留 tint/高光/sheen。按钮与悬浮层真折射不变。
- 开关（miuix Switch）、徽标、tooltip、加载指示器核过：本已
  兜底或原生绘制，边缘随高光边重绘一并变柔。

## 真机验收点

1. 点对话：新页滑入、列表向左视差退后并微微变暗、新页左缘有
   柔影，底栏同步沉下；返回：列表回正变亮、底栏随 cover 同步
   升起；预测返回拖拽时 cover 左角变圆、底栏跟手升起，取消
   原路回去、提交不跳变。起停柔和、不弹跳、不割裂；快速点开
   立刻返回可打断同路逆向。设置等二级页有视差无暗幕（已知
   限制）。长按选中工具栏弹簧升起不生硬；按钮按压压扁克制。
2. 长按选中对话/消息/下载：底部工具栏是液态玻璃胶囊，能透出并
   折射身后行/消息，图标无扁平圆底，删除为红色；媒体查看器
   工具栏半透明透照片。
3. 贴纸与表情设置页：未选中单选钮是清晰光滑圆环、无彩虹毛边；
   开关行标题/副标题文字干净锐利无重影；卡片边缘高光柔和、
   浅色下轮廓清晰不粗糙。
4. 底栏观感与 stage4.0 一致（canonical 未动）；120Hz 帧感不回退
   （本版多处关采样，只降不升）。
