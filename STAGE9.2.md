# Stage 9.2 评论返回分层 + 调速锁定修复

特皮 2026-12-25 17:13 反馈两条：评论区点进去直接返回应该到图片界面，而不是回到对话；加速锁定无效。

## 根因

### 评论返回直接退对话
评论抽屉（MediaCommentsDrawer）从未注册 BackHandler。单媒体页的
PredictiveBackDismiss 恒启用、刷视频流靠导航返回，抽屉打开时系统返回
直接被页面级处理接管，一次返回退回对话/退出刷视频流。

### 加速锁定无效
播放器倍速链本身无问题：MediaPlayback.mutableSpeed 跨页保持，
ExoVideoPlayer.start 每页应用 speed。锁定丢在手势收尾两处：
1. finishAdjust 用 changedToUp() 猜取消，但本层在 Initial pass 已
   consume 全部事件（含抬起），正常松手会被误判取消，锁定丢弃、
   恢复原速。
2. overlay 的同步 LaunchedEffect 在调速结束瞬间把临时倍速误写进
   lockedSpeed（或清掉锁定），与 finishAdjust 的写入竞态。

## 改动（4 个 .kt）

- MediaViewerScreen.kt：返回分层。commentsOpen/moreOpen/clearScreen
  任一打开时 PredictiveBackDismiss 禁用，BackHandler 按
  评论抽屉 → ···菜单 → 清屏 顺序逐层关；都关了预测返回恢复，
  再返回退媒体页回对话。DouyinChrome 传 onSpeedChosen 直写锁定。
- feed/VideoFeedScreen.kt：同款分层（评论 → ···菜单 → 调节菜单 →
  清屏），都关了返回由导航退刷视频流；传 onSpeedChosen。
- DouyinImmersive.kt：松手即按锁定判定，不再猜取消；锁定以调速中
  实时的 fingerInLock 为准（圆圈亮「松手锁定」就必锁），松手坐标
  兜底；先写 lockedSpeed+下发 SetSpeed 再清调速态；删同步 effect；
  新增锁定常驻胶囊（显示 actions.speed 真值，点按解锁回 1.0）；
  清屏倍速胶囊已锁定时点按直接解锁、未锁定才开档位菜单。
  删 changedToUp 无用 import。
- DouyinChrome.kt：新增 onSpeedChosen 回调透传
  DouyinChrome → DouyinRail → DouyinMoreMenu，···菜单选速直写
  lockedSpeed（选 1.0 即解锁），替代原同步 effect。

评论抽屉下滑关闭、点抽屉外关闭、X 关闭均未动。canonicalGlass
薄 tint 真折射零描边，未加白边，底栏未动。

## 回退
还原上述 4 文件至 Stage 9.1 即可，无数据迁移；lockedSpeed 为
内存态，重启即清。

## 真机验收
- 媒体页点评论开抽屉，系统返回手势/返回键先关抽屉回图片界面，
  再返回回对话；刷视频流同款（先关抽屉，再返回退流）。
- ···菜单打开返回先关菜单；清屏时返回先退清屏；调节菜单（刷视频）
  打开返回先关菜单。
- 评论抽屉下滑关闭、点外关闭不回归。
- 长按调速选 2.0 滑进中央圆圈松手，继续 2.0 播放，锁定胶囊显示
  「已锁定 2.0×」；上下翻页保持 2.0；点胶囊解锁恢复 1.0。
- 未滑进圆圈松手恢复锁定前倍速；···菜单选速后锁定胶囊同步；
  清屏时点倍速胶囊解锁回 1.0。
- 未编译（本地无 SDK），以上均待真机验证。
