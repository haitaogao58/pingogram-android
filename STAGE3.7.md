# Stage 3.7（2026-12-22）和头像一样的形状扩散 + 返回原路收回

念海原话：「要和头像一样的形状扩散」；stage3.6 反馈：返回直接闪回去，
没有原路返回动画。

## 形状来源与 morph 方式
- Avatar 发布原点时连同其实际形状多边形一起发布
  （AvatarShape.rememberPolygon：人=MaterialShapes.Circle、群组=
  Cookie9Sided 花瓣、频道=Cookie6Sided、收藏夹=Clover4Leaf、
  社区=Sunny、论坛=圆角方 RoundedSquare）。
- 对话封面 clip = Morph(头像多边形 → 全屏矩形) 的路径，随展开进度
  线性变形，同时 bounds 从头像 rect 线性长到全屏。p=0 时与头像轮廓
  严丝合缝（与 Material toShape 同样缩放居中放置），p=1 方角全屏。
  Morph 在捕获原点时构建一次，不逐帧构建。
- 返回走同一 morph 逆向：线性缩回头像原位置、原形状。
- NavHost 推送页保留 stage3.6 原点展开/收回（expandIn/shrinkOut），
  预测返回改为 seek 同一原点收回，不再 scale+fade。

## 返回闪退根因与修复
1. 按键返回经 PredictiveBackHandler 以单事件 progress=1 到达，
   seekBack(1) 把 clip 瞬间折到头像，退出动画再从全屏重播——闪。
   修：首事件即满进度判定为按键，不 seek，直接走线性收回。
2. 手势提交后 uncover 从 progress=1 动画，而 clip 已被手势 seek 到
   1-releasedAt，封面先跳回全屏再缩——闪。修：uncover 先 snap
   progress 到手指释放处再线性收回；gestureExit 改线性 tween。
3. 底栏在 Back 第一帧就弹回，观感整屏闪回。修：底栏等封面完全
   折回头像后才出现。

约束不变：线性匀速 300/260ms、跟手预测返回、无空白鬼影（下层不透明
保留、目标页先画）、首次点击预热、返回即时触摸。真机验收为准。

## 页签切换背景同步（录屏追加）
代理↔设置切换时 fade-through 让新页半透明淡入、旧页不透明保留：
内容先到、背景（sheet）后实、两页重叠鬼影。修：底栏页签同帧不透明
切换，背景与内容一起到，动效由底栏指示器承担；进/出均无淡入淡出。
