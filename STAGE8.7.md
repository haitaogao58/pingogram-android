# Stage 8.7 资料页音频与简介跳转

日期：2026-12-24。状态：本地完成，未推送，未编译（本地无 SDK）。

## 问题

特皮真机反馈：别人主页的音频似乎听不了也点不了暂停等，别人简介挂的别人跳转不了（截图：资料页音频卡显示暂停图标、15:24/29:33；简介「最爱最爱的老婆酱 @Smz47」）。

## 根因

1. 音频暂停状态不更新：`MusicPlayback.toggle()` 暂停/继续只调播放器，不更新 `isPlaying`；播放器 listener 只报告非用户主动的播放状态变化。于是点暂停后图标仍是暂停，再点仍走暂停分支，永远恢复不了，听感即无声且点不了。进度条在未播放且进度为 0 时禁用，未加载时 seek 直接返回，拖动无反应。
2. 简介链接点击被吞：简介与群描述文本包在 `SelectionContainer` 内，链接/mention 的点按被选择手势吞掉，`OpenMention` 链路（解析 username 查用户、打开资料页）本身完整但收不到点击。另 TDLib 未给实体的纯文本 `@username`/链接不成链接。

## 改动

- `feature/media/.../profilemusic/MusicPlayback.kt`：toggle 暂停/继续同步 `setPlaying`，图标与实际一致；未加载时 seek 先起播（流式下载）再 seek。
- `feature/media/.../profilemusic/ProfileMusicSection.kt`：进度条恒可拖，首次播放前也可 seek。
- `feature/profile/.../ui/ProfileSections.kt`：简介行去 `SelectionContainer`，长按复制简介（无障碍 Copy 动作保留），mention/链接可点。
- `feature/profile/.../chatinfo/ChatInfoSections.kt`：群描述行同款。
- `feature/profile/.../ui/PlainBioLinks.kt`（新）：纯文本 `@username`、`https://`/`www.`/`t.me/` 链接补 mention/URL 实体，已有实体覆盖处不重复；查不到用户走既有小胶囊 snackbar 提示。

玻璃规格未动：canonicalGlass 薄 tint 真折射零描边，未加白边，未动底栏。

## 回退

还原上述 4 个改动文件并删除 `PlainBioLinks.kt` 即回到 8.6 行为（音频暂停状态 bug 与简介链接被吞一并恢复）。

## 真机验收

- 资料页音频：点播放有声，点暂停真停且图标变播放，再点继续；拖进度条 seek 到位；未下载歌曲点播放触发流式下载并出声；首次播放前拖进度条起播并定位。
- 简介点 `@Smz47` 打开其资料页；简介普通链接可点打开；长按简介复制全文并有提示。
- 群描述 `@`/链接同款可点，长按复制。
- 不回归：资料页其他行点按/长按、共享媒体、底栏玻璃。

## 自查与风险

改动 .kt 重复 import 无、括号平衡（PlainBioLinks 计数差为正则字符串内括号）、无新增冗余判空、新增行不超 120 列（ProfileSections 两处超长为既有注释行）。风险：行 onClick 空实现与文本链接手势的仲裁为真机行为（子链接应优先，待实测）；未加载 seek 时播放器 prepare 后 seek 的落点待实测；detekt/ktlint 格式。全部真机项未验证。
