# Stage 6.9 — 错误吐司 bug（后台失败不许弹「出现错误。请重试。」）

本地无 Java/Android SDK：**未编译、未真机验证**，静态定位+静态复核。
推送与 CI 由主代理执行。

特皮 17:18 录屏（6 秒，讨论群，消息正常显示、无主动操作）：底部玻璃吐司
「出现错误。请重试。」持续数秒，期间日期胶囊「今天」出现、一条气泡闪现
拉伸变粉。抽帧确认：吐司约第 1 秒出现，列表未滚动，新消息随后到达。

## 触发路径枚举

文案 = `error_unknown`，只经 `errorMessage()` 产生；聊天页入口是
`ChatEffect.ShowError` → `ChatRoute` snackbar。debug 包对 Unknown 会显示
代码详情，录屏是无详情版式，说明错误多半不是 Unknown，或经
`showDetails=false` 的宿主。全部 ShowError 发出点分类：

| 类别 | 路径 | 录屏场景可能？ |
|---|---|---|
| 后台补载/同步 | `ChatWindow.syncInBackground`、behind-cache fill | 失败原本静默（结果被丢弃），不弹——但也**不重试、不记日志**，补载死了没人知道 |
| 历史分页 | `loadOlderPage/loadNewerPage` | 不弹吐司，错误进列表边缘内联重试；但**一次失败就停**，无自动重试 |
| 跳转 | `showMessage/showNewest` 失败 | **会弹**；且跳转被新跳转取代/离开后，旧跳转失败仍弹——请求没人等了还报错 |
| 自动下载 | `ChatAutoDownloads` 预取下载 | 结果被丢弃不弹，但不记日志 |
| 用户动作 | 转发/反应/编辑/加入/文件下载/播放/讨论串打开等 | 录屏无主动操作，不像；保留提示但需去重 |
| 已读上报 | `MessageViews.flush` | 只记 log，不弹（正确） |
| thread 状态 | `ThreadState.Failed` | 进错误页不弹吐司 |

最可能：一次已被取代/无人等待的跳转或讨论串打开失败迟到弹出，或用户
动作类失败与录屏开始前动作的延迟到达。静态无法锁定唯一发出点——这正是
本版先补「来源标记+日志」的原因：下次复现，代理日志导出直接写明 source。

## 改动

1. **来源标记**：`ChatEffect.ShowError(error, source="user-action")`；
   跳转 `jump-to-message/jump-to-newest`、文件 `file-download`、播放
   `playback`、讨论串 `thread-open` 分别标记，其余用户动作默认。
2. **吐司去重冷却**（`ChatRoute` 收集器）：同 source+同错误 30 秒内只弹
   一次，后续抑制；每次都记 `OpenChatLog.error`（source/类型/code/
   suppressed，无内容/ids/密钥），随代理日志导出。
3. **被取代的跳转不报错**：`showMessage/showNewest` 失败时仅当该跳转仍是
   当前跳转才弹吐司，否则只记日志（取消/取代误报根除）。
4. **后台补载静默重试**：behind-cache fill 失败/超时记日志并转
   `syncInBackground`；后台同步失败退避重试 3 次（1s/2s/3s），全程无吐司、
   无指示，终局失败只记日志。断网进群：历史可见、不刷屏；网络恢复后
   重试窗口内自动补齐，窗口外下次打开/分页再补。
5. **分页静默重试**：更旧/更新页失败且边缘仍近时退避重试 3 次，之后才
   显示原有内联错误+可点重试（不弹吐司的既有行为保留）。
6. **自动下载失败记日志**：预取下载失败写 error 日志，仍不弹吐司。
7. **气泡闪现拉伸**：behind-cache 补载成功时若目标与已显示的 provisional
   锚点相同，不再 `showLoaded` 重锚定（历史流自行合并新页），消除列表
   重排版导致的气泡闪现/拉伸。变粉若为高亮残留，真机再看——本版未动玻璃。

`OpenChatLog` 新增 `error()`（`[error]` 前缀行），与打开耗时同一环形缓冲、
同一代理日志导出段。

## 回退点

- 去重/日志：删 `ChatRoute` 收集器头部 6.9 块与冷却常量。
- 来源标记：`ShowError` 删 source 参数及各标记点（默认参数，删点不破调用）。
- 跳转守卫：恢复无条件 ShowError。
- 后台/分页重试：恢复单次调用；常量 `BACKGROUND_RETRIES/BASE` 一并删。
- 重锚定守卫：behind-cache 成功恢复无条件 showLoaded。
各项独立可回退。

## 验收

1. 讨论群停留/滚动数分钟：不弹「出现错误」吐司；气泡无闪现拉伸。
2. 断网（关代理节点/飞行模式）进已开过的群：历史可见、无错误吐司刷屏；
   恢复网络后新消息自动补进（或下次打开补齐）。
3. 快速连点引用跳转/置顶跳转：只有最后一次的结果提示，旧跳转失败不弹。
4. 同一用户动作连续失败（如断网点文件下载两次）：30 秒内只弹一次。
5. 代理页导出日志含 `[error] toast source=…` / `background-fill failed` 等行。

## 编译风险 / 未确认

- 未编译。`ShowError` 新参数带默认值，既有构造与相等比较不受影响；
  `ChatRoute` 新增 import（OpenChatLog/DomainError，core:common 已被
  feature:chat 依赖，6.8 已确认）；`ChatWindow` 新增 `delay` import；
  `ChatAutoDownloads` 新增 OpenChatLog/Outcome import。括号平衡已逐文件核。
- 录屏吐司的唯一发出点静态未锁定（见枚举）；本版以来源日志+去重+
  后台静默三件套保证「不再打扰+下次可定位」，不声称已找到那一次的真凶。
- 气泡变粉未完全解释：重锚定守卫针对拉伸/闪现，粉色若仍出现需真机截图。
