# Stage 8.9 音频播放器（黑胶）+ 音乐收藏 + 流式播放

特皮 2026-12-25 01:08 需求：QQ 音乐式黑胶全屏播放器、心形收藏、左下播放模式（单首循环/列表循环/随机/列表反转）、右下列表（正在播放+音乐收藏，不要垃圾桶/添加/下载/叉/拖拽横杠）、音乐收藏按本账号记录；追加：音乐支持流式播放。

## 入口
- 对话内点音频消息播放：自动打开全屏黑胶播放器（语音消息不打开）。
- 共享媒体「音乐」页签点行：经 core/ui `MusicPlayerRequests` 请求 app 播放器打开（长按「在对话中显示」不变）。
- 资料页音乐卡点歌名：打开同款黑胶弹窗（封面仍开原播放列表 sheet），点开即播放。
- 迷你条（now-playing pill）点歌名：回全屏；语音仍开对话。关闭播放器音乐继续，迷你条+媒体通知可暂停/切歌（既有 SessionControls 不回归）。

## 播放器 UI（core/ui/music/MusicVinylPlayer.kt，聊天与资料页共用）
- 黑胶唱片不用液态玻璃：Canvas 黑盘+纹路，播放时 18 秒一圈旋转，暂停停转（角度归零，见未验证）；中心封面（albumCoverThumbnail），无封面音符默认图，中心小圆孔。
- 背景：设了全局壁纸时壁纸模糊+薄纱；没设纯色 surface。
- 歌名大字+作者左下，心形在右侧同高（已收藏红心实心、未收藏描边）。
- 进度条可拖（拖动中不被 ticker 拉回，松手 seek）+当前/总时长。
- 底栏：左下模式胶囊（文案明示当前档，点按轮换）、上一首、中央 72dp 玻璃大圆暂停/播放、下一首、右下列表钮。其余按钮 canonicalGlass 薄 tint、Half 真折射、零描边；底栏未动。
- 列表抽屉下半屏两页签「正在播放」「音乐收藏」：当前曲高亮加粗，点按切歌；收藏长按移除；无垃圾桶/添加/下载/叉/横杠。

## 队列与模式语义
- 聊天队列：当前会话共享媒体 Music 第一页（最新优先，最多 100 首）即队列顺序，当前曲不在页内时置于队首。资料页队列：该用户资料音乐列表顺序。
- 单首循环：播完重播本首；手动上下首仍按队列走。
- 列表循环：下一首 index+1，队尾绕回队首；上一首反之。
- 随机：随机另一首（队列只有一首时重播）；手动上下首同随机。
- 列表反转：下一首 index-1、上一首 index+1（绕回），治共享媒体最新优先与预期相反。
- 模式持久化 DataStore `music.play_mode`，聊天与资料页共用同一档。
- 播完自动续播按模式（此前歌曲播完即停）；通知/耳机上下首同样按模式走队列。

## 音乐收藏存储
- domain `MusicLibraryRepository` + DataStore 实现，设置库内：
  - 模式键 `music.play_mode`（枚举名）。
  - 收藏键 `music.favourites.<账号槽位>`（string set，按本账号分键），每条
    `heartedAt|chatId|messageId|fileId|durationSeconds|coverFileId|title|performer`（文本 URL 转义），按 heartedAt 倒序即最新收藏在前；坏条目丢弃不崩。
- 聊天歌曲收藏存 chatId+messageId+fileId+封面 fileId；点收藏先按 chatId/messageId 取回消息验证仍是音乐，再流式播放；来源已删/取不到弹小胶囊「这首收藏的来源已删除，无法播放」，不崩、不误播。
- 资料页歌曲无消息定位，收藏存 chatId=0、messageId=fileId；聊天播放器点这类收藏直接按 fileId 流式播放；资料页收藏页签点按只切到本页列表内同 fileId 的歌（不在列表则无动作）。
- 心形再点取消收藏；收藏页签长按移除。

## 流式播放
- 聊天音乐不再整文件下载完才播：`AudioPlayer.playStream` → ExoAudioPlayer 以 TdlibDataSource（core/ui，既有 ADR-0028 链路，资料页音乐同款）建 MediaSource，边下边播。
- seek 到未下载位置：DataSource 在该 offset 发起分段下载续播，不等整文件。
- 队列切歌、收藏点播、共享媒体点播同走流式。语音/圆视频仍整文件下载（听筒/倍速逻辑不变）。
- FileStreamRepository 经 Provider 按当前账号取，播放器释放后重建不串账号。

## 改动文件
- 新增：core/domain `MusicLibraryRepository.kt`、core/datastore `DataStoreMusicLibraryRepository.kt`、core/ui `music/MusicVinylPlayer.kt`、feature/chat `nowplaying/MusicPlayerHost.kt`、本文件。
- core/datastore di/DataStoreModule 绑定；app PingogramApp 挂 MusicPlayerHost。
- feature/chat：ChatPlayback（队列/模式/收藏/流式/自动续播）、AudioPlayer.playStream、ExoAudioPlayer 流式数据源、PlaybackAccount/PlayerModule 接线、PlaybackControls.NowPlaying 补 fileId/coverFileId、NowPlayingViewModel/Slot/TabsPill 歌曲点名开播放器。
- feature/media profilemusic：MusicPlayback 模式推进+上一首、ViewModel 接收藏库、UiState 弹窗/模式/收藏、Section 黑胶弹窗+歌名点开。
- feature/profile：SharedMediaActions.onPlayMusic、音乐行点按开播放器、ProfileRoute/ChatInfoRoute 接线。

## 回退
- 播放器 UI 与入口：撤 MusicPlayerHost 挂载与 pill/共享媒体/资料页入口即回到迷你条+卡片播放；ChatPlayback 队列推进撤 onEnded 音乐分支恢复播完即停。
- 流式：ChatPlayback 音乐分支改回 downloaded() 整文件即回退，playStream 可留不用。
- 收藏/模式数据在设置 DataStore，删键即清空，不影响账号数据。

## 真机验收
1. 对话点一首大音频（未下载）：秒出声、全屏黑胶旋转、歌名作者左下、心形右侧；拖进度到后段未下载处，短暂缓冲后从该处续播。
2. 暂停黑胶停转、图标变播放；再点继续。关闭播放器音乐继续，迷你条点歌名回全屏，通知栏可暂停/下一首。
3. 四模式逐档点：文案轮换且杀进程记住；列表循环队尾绕回、单首循环播完重播、随机不连播同一首、列表反转下一首往旧歌走（与共享媒体顺序相反）。
4. 列表抽屉：正在播放高亮当前、点任意一首切歌流式出声；无垃圾桶/添加/下载/叉/横杠。
5. 心形收藏变红，杀进程重开仍在收藏页签；点收藏跨会话播放；长按移除；删掉来源消息后再点收藏提示不可播放不崩。
6. 共享媒体音乐行点按直达播放器；资料页点歌名开黑胶、模式与收藏与聊天一致；语音消息播放不弹播放器、倍速/听筒不回归。
7. 设全局壁纸时播放器背景为壁纸模糊；取消壁纸纯色底；暗色模式可读。

## 未验证 / 风险
- 本地无 SDK，未编译；CI 为准。
- 黑胶暂停角度归零（非停在当前角度），手感待真机看。
- 队列只取共享媒体第一页 100 首，超长会话队尾绕回队首而非继续翻页。
- 资料页收藏页签含聊天收藏，点按不在本页列表时无动作（聊天播放器可播全部）。
- ExoAudioPlayer 新增 Provider<FileStreamRepository> 注入与 MediaSourceFactory，语音路径同走 DefaultDataSource，待真机确认语音不回归。
- detekt/ktlint 格式（长行已自查 ≤120、重复 import 无、括号平衡）。
