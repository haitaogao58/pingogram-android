# Stage 3.8（2026-12-22）回退中心铺满 + Turrit/官方动效统一

念海反馈 stage3.7 头像形状扩散：「还是没有实现」「现在看的非常割裂」，
提议回归最初版本，并说「turrit这个项目的动画不错也是飞机」。

## 回退
- 头像形状扩散/原点展开全部撤掉：对话封面 clip 回中心圆角带
  （CenterBandShape），NavHost 推送页回 centerExpandEnter/Exit，
  Avatar 原点注册表（AvatarOrigin.kt）删除，Avatar 不再发布 bounds。
- 保留：返回原路逆向动画不闪（按键/手势/返回钮同一中心带收回，
  预测返回 seek 同一 fold）、页签背景同帧不透明切换、首次点击
  预热+首帧门、线性匀速进 300ms/退 260ms。

## Turrit 调研
- Turrit（SEASTAR FUTURE，iturrit.com/turrit.org）是闭源第三方
  Telegram 客户端，GitHub 无其源码仓库；官网/App Store 自述
  「built on the open-source code and Telegram API」「built on the
  latest Telegram codebase」——动画即官方 Telegram Android 代码库
  （DrKLO/Telegram，GPL）那套。
- 官方手法（翻其源码对照）：全应用一条插值曲线
  CubicBezierInterpolator.EASE_OUT_QUINT、时长集中在 320–380ms；
  整页作为一个整体移动（fragment transition），背景与前景同层
  同步；列表 item 动画 350ms 同曲线、关 change animations；
  按压即时反馈。割裂感的反面就是：一个时钟、一个曲线族、
  整页一起动，没有元素各走各的。
- 落地（与念海线性标准合并）：页面转场仍线性匀速（他的第一
  标准），但所有页面共用同一 timing token
  （GlassSprings.navLinearEnter/Exit，Motion 不再写死 tween）；
  预测返回 seek 与按键同一中心 fold，不再 scale+fade 另一套；
  列表 placement/按压/弹出保留 KSU 弹簧族（stage3.4），时长
  与页面转场同量级。背景前景同层：中心带是不透明揭示，下层
  静止，aurora 不相对滑动（stage3.5）。

真机验收为准：点对话中心上下线性铺满、返回原路收回不闪、
页签切换背景同帧、整体不再割裂。
