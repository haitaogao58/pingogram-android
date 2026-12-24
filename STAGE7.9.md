# Stage 7.9 — 共享媒体长按菜单（在对话中显示 / 完整文件名）

本地无 Java/Android SDK：未编译、未真机验证，靠 CI + 真机验收。只改本地源码，未推送。

特皮 2026-12-24 13:20 截图（共享媒体「照片和视频」网格），原话：
共享媒体里面每一个视频，每一个文件，每一个音频这个可以长按，然后进
对话，或者长按显示全名。

## 做了什么

共享媒体各页签（照片和视频 / 文件 / 链接 / 语音 / 音乐 / GIF）每一项
支持长按，触觉反馈（LongPress）后弹出液态玻璃菜单，锚定该项：

1. 「在对话中显示」：复用既有 `onOpenMessage(chatId, messageId)` →
   `navigateToChat(chatId, messageId)`，与文件/语音短按、置顶/搜索跳转
   同一条定位高亮路径（7.8 本地先瞬移 + 后台补上下文），不新开跳转逻辑。
2. 「显示完整文件名」：复用 7.7 完整文件名弹窗形制（见下抽共用），
   换行多行全显、可选中、超长滚动、「复制文件名」复制后关闭
   （Android 13+ 系统确认复制；更低版本此界面无 snackbar host，
   复制后无提示，属已知取舍）。链接项为「显示完整链接 / 复制链接」，
   全显完整 URL。无名字的项（语音、无 caption 的照片、文件名与
   caption 皆空的视频/GIF）菜单只有「在对话中显示」一项，不置灰占位。

短按行为不变：网格开查看器、文件/语音/音乐进对话定位、链接开浏览器。
网格项用 `combinedClickable`（原 `clickable`），列表行用
SegmentedListItem 的 `onLongClick`；菜单为单组霜化 canonicalGlass
（GlassTint.Menu、Fallback 采样、薄 tint 真折射零描边，
`LocalGlassFrosted` 包裹），与成员长按菜单同形制。底栏未动。

## 完整名字的来源

- 视频/GIF：domain `Video`/`Animation` 此前没带 TDLib 的 `file_name`，
  本版新增 `fileName: String = ""`（带默认值，全部既有构造点不变）
  并在 `MessageMediaMappers` 贯通；为空时退 caption 全文。
- 照片：无文件名，用 caption 全文；无 caption 则无此菜单项。
- 文件：`Document.fileName`；音乐：`Audio.fileName`，为空退 title；
  语音：无名字。链接：完整 URL。
- `SharedMediaItem.Media/File` 新增 `fileName: String? = null`，
  `SharedMediaMapper` 填充；预览数据构造点靠默认值不变。
  item 的 `toString()` 本就省略名字，不泄露。

## 顺带修的真 bug：玻璃行长按被吞

`GlassMaterialSegmentedListItem` 两个可点击重载声明了
`onLongClick`/`onLongClickLabel`（及 `interactionSource`/
`verticalAlignment`）却从未转发给 Material 的 SegmentedListItem，
所有分段行长按被静默吞掉——包括既有的成员行长按菜单、资料页
长按复制手机号。本版补齐转发，这两处既有长按随之恢复（本就是
设计意图），真机验收时一并看。

## 弹窗抽共用

7.7 的 `FileNameDialog` 在 feature/chat 且 internal，profile 用不了。
抽到 core/ui `FullTextDialog(title, text, copyLabel, onCopy, onClose)`
（玻璃 AlertDialog 形制与 7.7 完全一致，关闭文案走 core/ui 新增
`dialog_close`），chat 的 `FileNameDialog` 改委托它，行为不变；
共享媒体直接用 `FullTextDialog`。

## 改动文件（14）

- `core/domain/.../model/Media.kt`（Video/Animation 加 fileName）
- `core/data/.../mapper/MessageMediaMappers.kt`（贯通 file_name）
- `core/ui/.../component/FullTextDialog.kt`（新）
- `core/ui/.../glass/GlassMaterial.kt`（转发 onLongClick 等）
- `core/ui/src/main/res/values{,-zh-rCN}/strings.xml`（dialog_close）
- `feature/chat/.../ui/FileNameDialog.kt`（改委托）
- `feature/profile/.../ui/SharedMediaUiState.kt`（item 加 fileName）
- `feature/profile/.../ui/SharedMediaMapper.kt`（填 fileName）
- `feature/profile/.../ui/SharedMediaRows.kt`（长按+菜单+弹窗）
- `feature/profile/.../ui/SharedMediaContent.kt`（传 onShowInChat）
- `feature/profile/src/main/res/values{,-zh-rCN}/strings.xml`
  （在对话中显示/显示完整文件名/显示完整链接/复制文件名/复制链接）
- `STAGE7.9.md`（本文件）

## 回退点

- 删 SharedMediaRows 的长按与菜单、SharedMediaContent 的
  onShowInChat 传参即回 7.8 共享媒体行为；item/mapper 的 fileName
  与 domain fileName 可留（无副作用）或一并删。
- GlassMaterial 转发四行删掉即回长按被吞的旧行为（不建议）。
- FullTextDialog 抽取可单独回退：chat FileNameDialog 恢复内联实现。

## 真机验收

1. 共享媒体「照片和视频」长按视频：震动 + 玻璃菜单弹出；
   「在对话中显示」进对话定位高亮该视频（秒到，不全屏转圈）；
   「显示完整文件名」全显真文件名（无文件名时为 caption），
   复制后粘贴核对完整。长按照片同理（无 caption 时只有一项）。
2. 文件/音乐页长按：菜单两项，完整文件名全显可复制；
   语音页长按只有「在对话中显示」；链接页长按「显示完整链接」
   全显 URL 可复制；GIF 页长按同视频。
3. 短按不变：网格开查看器、文件进对话、链接开浏览器；
   长按后松手不误触短按，菜单外点按/返回关闭菜单。
4. 群聊/频道资料页与私聊资料页共享媒体都验一遍；双栏（平板/
   折叠）下菜单锚定与进对话不串 pane。
5. 顺带恢复的两处长按：成员行长按出成员菜单、资料页长按
   手机号复制；对话内长按文件「显示完整文件名」不回归（7.7）。
6. 7.3 转圈守卫、7.5 吐司守卫、7.6 话题转场、7.7 空窗口、
   7.8 刷视频/引用跳转、评论三态、角标、横滑、保活不回归。

## 编译风险 / 未验证

未编译。自查：改动 .kt 重复 import 无、括号平衡全过、新增行
≤120 列（GlassMaterial 四处超长为既有行）、无新增冗余判空、
strings XML 解析通过。

风险：Material3 1.5 `SegmentedListItem` 的 `onLongClick`/
`onLongClickLabel`/`interactionSource`/`verticalAlignment` 参数名
与玻璃包装层声明一致（包装层本就照其签名写的）——若底层签名
不同，CI 会在 GlassMaterial 两处报错，改名即可；
`combinedClickable(onLongClickLabel=)` 仓内已有先例；
`Video`/`Animation` 加字段影响 data class equals（fileName 来自
TDLib 稳定，构造点靠默认值）；`FullTextDialog` 的玻璃弹窗签名
照 7.7 FileNameDialog 原样搬；菜单 Triple 解构与
`DropdownMenuPopup/Group` 照 MemberRows/CallButtonMenu 先例；
detekt/ktlint 格式。

未验证：全部真机项；视频 file_name 在真机上是否普遍有值
（TDLib 对部分视频可能给空，此时退 caption，菜单仍可用）；
Android 12 及以下复制无提示的观感。
