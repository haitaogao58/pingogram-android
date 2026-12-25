# Stage 9.7 — 本地编辑他人消息文本（娱乐功能）

特皮纠正原话：「我要的是编辑他说的话😭😭😭」。Stage 9.6 本地编辑信息保留，本版新增本地改写他人消息说的话，仅本机可见，不改服务器、不通知对方，真实消息不变，转发出去的仍是原文。不加「本地已编辑」标记，整活到底；长按菜单可恢复。

## 做了什么

- **入口**：长按他人消息，菜单新增「本地编辑这条消息」（与 9.6「本地编辑信息」并列）。自己消息不出现（走原编辑）；无文本/说明文字的内容（贴纸、服务消息等）不出现。频道帖也可改。
- **弹窗**：液态玻璃弹窗（canonicalGlass 经 GlassMaterialAlertDialog，薄 tint、真折射、零描边，未私加白边，未动底栏），预填当前显示文本；保存即生效，已有改写时弹窗内有「恢复原样」。保存空文本等于恢复原样。
- **可编辑范围**：文本消息全文；图片/视频/GIF/语音/音频/文件/付费媒体的说明文字（caption，原本没有说明的也可加上）。改后为纯文本，原格式实体与链接预览去掉。
- **生效面**：
  - 气泡文本/说明文字即时变（history 流 combine 覆盖，保存当场刷新）；
  - 引用该消息的引用块（repliedMessage 与 history 内引用同源覆盖，预览函数兜底）；
  - 对话列表最后一条预览（chatList/chat/chats/getChat 的 lastMessage 覆盖，保存后列表即时刷新）；
  - 全局搜索结果文本、置顶条、书签等一切走 `messagePreviewText` 的预览。
- **存储**：DataStore（settings 文件）按账号槽位分键 `local_message_text.<slot>`，string set 一条消息一条编码（chatId|messageId|text，文本转义），杀进程保留；空文本自动删条目。

## 实现要点

- domain 新增 `LocalMessageTextRepository` + `LocalMessageKey` + `LocalMessageTextState`（预览同步读的 StateFlow，同 9.6 LocalIdentityState 形制），及 `Message.withLocalText(overrides)` / `MessageContent.localText` / `withLocalText(text)` helper；自己消息永不覆盖。
- 覆盖只在数据离开仓储时应用，窗口与缓存里始终是真实消息：`TdlibMessageRepository.history/knownMessage/message/repliedMessage`、`TdlibChatRepository.chatList/chat/knownChat/chats/getChat/privateChat` 的 lastMessage、`TdlibSearchRepository.foundMessages`；两仓储把覆盖镜像进 `LocalMessageTextState`，`core/ui` 的 `messagePreviewText` 同步兜底（已覆盖的消息重复应用同文本，无副作用）。
- 长按菜单按 9.6 同款接线：MessageAction / ChatEvent / ChatEffect / actionsOf 条件 / sheet 标签图标 / ChatRoute 弹窗宿主；编辑器 VM 在 feature/chat，共用 core/ui 弹窗与 domain 仓储，保存先更新 `LocalMessageTextState` 即时生效，DataStore 流随后确认。
- 转发走消息 id 向 TDLib 请求，本地覆盖不外发；复制文本复制的是显示文本（改后的）。

## 改动文件

新增：
- `core/domain/.../repository/LocalMessageTextRepository.kt`
- `core/datastore/.../DataStoreLocalMessageTextRepository.kt`
- `core/ui/.../component/LocalMessageTextEditDialog.kt`
- `feature/chat/.../ui/LocalMessageTextEditorViewModel.kt`
- `STAGE9.7.md`

修改：
- `core/datastore/.../di/DataStoreModule.kt`（绑定）
- `core/data/.../di/AccountDependencies.kt`（传入仓储）
- `core/data/.../repository/TdlibMessageRepository.kt`（history 等应用覆盖）
- `core/data/.../repository/TdlibChatRepository.kt`（lastMessage 应用覆盖）
- `core/data/.../repository/TdlibSearchRepository.kt`（搜索结果应用覆盖）
- `core/ui/.../text/MessagePreview.kt`（预览兜底）
- `feature/chat/.../ui/MessageActionsUiState.kt`、`ChatEvent.kt`、`ChatEffect.kt`、`ChatMessageActions.kt`、`ChatMessageEvents.kt`、`MessageActionsBottomSheet.kt`、`ChatRoute.kt`
- `feature/chat/src/main/res/values/strings.xml`、`values-zh-rCN/strings.xml`

## 回退

删新增文件并还原上述修改即可；DataStore 中 `local_message_text.*` 键残留无害（无代码读取）。

## 真机验收

1. 群里长按他人文本消息 →「本地编辑这条消息」→ 改字保存 → 气泡立刻变新文本，无标记。
2. 长按他人图片消息改说明文字（或给无说明图片加一句）→ 气泡说明变。
3. 引用该消息发一条 → 引用块显示改后文本；退回对话列表，若该条是最后一条，预览显示改后文本。
4. 杀进程重开仍在；长按 → 本地编辑这条消息 → 恢复原样 → 全部还原。
5. 转发改过的消息到别处 → 对方看到的是原文。
6. 自己消息长按无此项；换账号槽位互不影响（多账号时）。

## 未验证 / 风险

- **未编译**（本地无 SDK），靠 CI。风险点：history/chatList 的 combine 流类型、编辑器 VM 的 flatMapLatest 链类型、ChatRoute 内第二个 hiltViewModel、弹窗 TextField label 参数（同 9.6 已过 CI 的形制）。
- 搜索仍按原文匹配（TDLib 索引的是真实消息）：搜改后的词搜不到，搜原文能搜到且结果显示改后文本。
- 置顶消息页长按菜单有此项但点了无反应（同 9.6 本地编辑信息在置顶页的现状，effect 被映射为 null）；在对话内长按即可。
- 相册整组消息改的是长按的那一条的说明；气泡显示的是组内带说明的那条，改其他条可能看不见变化。
- 多账号后台收集其他账号时 `LocalMessageTextState` 可能被非活跃账号覆盖短暂翻转（预览闪一下），单账号无此问题。
- 对方之后真编辑了该消息，本地改写仍盖住新文本，直到恢复原样。
