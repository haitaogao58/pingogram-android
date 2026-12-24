# Stage 8.1 — 下载关不掉

本地无 Java/Android SDK：未编译、未真机验证，靠 CI + 真机验收。只改本地源码，未推送。

特皮 2026-12-24 13:35 三张截图，原话：关不掉。正在下载 3.9 GB 文件，
通知「正在下载 1 个文件」长按只有系统通知选项，应用内下载列表该文件
只有播放钮和进度环，点按/长按无暂停取消入口，无法停止下载。

## 根因

同一文件有两条下载通道：TDLib 下载列表用列表自己的 download id，
普通 `downloadFile`（自动下载、媒体/刷视频预取、流式播放）用普通 id，
`cancelDownloadFile` 只停普通那条，`toggleDownloadIsPaused` 只停列表那条。

- 下载列表暂停只调 `toggleDownloadIsPaused`：列表停了，普通下载继续，
  所以行上显示播放钮（已暂停）而通知进度还在涨（879 MB → 0.91 GB）。
- 通知「取消」动作其实存在（`TransferNotificationBuilder` 的 action +
  `TransferCancelReceiver`），但折叠态 ColorOS 不显示动作按钮，长按只出
  系统通知菜单；且 `cancelAll` 只调 `cancelDownloadFile`，对列表下载
  无效，点了也停不掉。
- 下载列表没有取消入口：只有暂停/继续圆钮，长按是进入多选，
  移除要走多选 + 确认弹窗。

## 改动

取消语义：停两条通道 + 移出下载列表（已下载部分保留在手机上，
回对话可重新下载）；暂停语义不变（留在列表，可继续），但同样停
普通下载。用户取消/暂停的文件打会话内标记，自动下载与预取
（Prefetch/Background 优先级）不再自动重拉；用户再次明确下载
（Requested / 加入列表 / 继续）清除标记。正在看的媒体（Visible）
照常下载。标记只存内存，不落盘。

- `TdlibTransferRepository`：新增用户取消标记集
  （mark/clear/isUserCancelled）；`cancelAll`（通知取消）对每个下载
  先移出列表再取消普通下载，并打标记。
- `TdlibDownloadsRepository`：`setPaused(true)`/`setAllPaused(true)`
  额外取消普通下载并打标记，继续时清标记；`remove`（含行取消、
  多选移除）取消普通下载并打标记；`add` 清标记。
- `TdlibFileRepository`：Prefetch/Background 下载遇标记直接跳过；
  Requested 与 `downloadFromMessage` 清标记；`pauseDownload`
  （对话内暂停）打标记。
- 下载列表行（`DownloadRows`）：下载中暂停/继续钮旁新增取消钮
  （玻璃图标钮，点按立即取消并移出列表）；长按改出霜化液态玻璃
  菜单（取消下载 / 在对话中显示 / 显示完整文件名 / 选择），
  多选模式下长按仍为选中/取消选中；完整文件名复用 7.7/7.9 的
  `FullTextDialog`，可复制；无障碍自定义动作新增取消下载。
- `DownloadsEvent.Cancel` + ViewModel 直达 `repository.remove`
  （不弹确认，失败走既有 snackbar）。
- 通知动作改名「取消下载」（中英文），渠道与保活/消息通知分离不变；
  取消后传输结束，`TransfersWorker` 随之结束、通知消失。
- 字符串：feature/chats 中英文各新增 3 条，core/notifications
  中英文改名 1 条。

canonicalGlass 薄 tint 真折射零描边（菜单同 7.9 共享媒体菜单形制），
未私加白边，未动底栏。自动下载设置、媒体预取、保活、通知分离开关
未改逻辑。

## 回退

逐文件回退即可：核心三仓储恢复只停单通道，行 UI 恢复长按多选。
标记集为纯内存，无数据迁移。

## 真机验收

1. 下载大文件后，下载列表点取消钮：立即停止、行消失、通知消失。
2. 下载大文件后，展开通知点「取消下载」：立即停止、通知消失。
3. 暂停后通知进度不再增长；继续后恢复下载。
4. 取消后回对话/刷视频滑过该文件：不自动重新下载；手动点下载可下。
5. 长按下载行出菜单：在对话中显示定位高亮、完整文件名全显可复制、
   选择进入多选；多选移除/全部暂停不回归。
6. 自动下载、刷视频预取、保活、频道通知默认关不回归。

## 编译风险 / 未验证

- `TdApi.FileDownload` 类型名照 `DownloadMappers` 既有用法；
  `DropdownMenuPopup/Group` 照 7.9 共享媒体菜单形制；
  `ic_close/ic_chat/ic_description/ic_check_circle` 均为 core/ui 既有图标。
- 未验证：全部真机项；通知动作在 ColorOS 折叠态仍需展开才可见
  （系统行为），但展开后取消真实有效；流式播放中的文件取消后
  若仍在播放页，播放流可能继续拉取当前片段（Visible/流通道），
  离开播放页即停。
