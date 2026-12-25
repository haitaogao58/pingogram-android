# Stage 9.6 — 本地编辑他人信息（娱乐功能）

特皮原话：「能不能做个娱乐功能，编辑他人信息」「就本地只有自己能看见，可以编辑人家的信息就行，就群里面发的消息」。

## 做了什么

本地覆盖他人显示信息，仅本机可见，不改服务器、不通知对方，真实身份（id / 用户名 / 手机号）不变：

- **入口一（群聊）**：长按他人消息，菜单新增「本地编辑信息」（自己的消息、频道帖不出现）。
- **入口二（资料页）**：他人资料页「更多」组新增「本地编辑信息」行（自己账号不出现）。
- **编辑项**：显示名、头像（相册选图，OpenDocument + persistable 授权）、简介/签名。留空保持原样；「恢复原样」清除单人覆盖。液态玻璃弹窗（canonicalGlass 经 GlassMaterialAlertDialog，薄 tint、真折射、零描边，未私加白边，未动底栏）。
- **生效面**：
  - 群消息气泡头名字与头像（UserRepository 应用覆盖后全链路跟随）；
  - 对话列表私聊行标题（本地身份名优先于 FR-X20 本地名，联系人也显示）与头像；
  - 资料页名字、头像、简介；
  - 其余一切读 User / Avatar(id) 的地方（成员列表、搜索等）顺带跟随。
- **存储**：DataStore（settings 文件）按账号槽位分键 `local_identity.<slot>`，string set 一人一条编码（userId|name|bio|avatarUri，文本转义），杀进程保留；空覆盖自动删条目。

## 实现要点

- domain 新增 `LocalIdentityRepository` + `LocalIdentityOverride` + `LocalIdentityState`（UI 按 id 同步读头像覆盖的 StateFlow）。
- `TdlibUserRepository` 注入 `AccountSlot` + `LocalIdentityRepository`（经 `AccountDependencies` 从 app 图传入），users/profiles/user/knownUser/getUser 统一应用覆盖，当前用户永不覆盖；覆盖变化使 users 流重发，气泡/列表即时刷新。
- `User` 新增 `localIdentityName` / `localBio` / `localAvatarUri` 三个本地字段（默认 null）。
- `Avatar` 按 id 查 `LocalIdentityState`，有本地头像 URI 时盖过真实头像（私聊 chatId == userId，列表与资料同源）。
- 长按菜单按 Stage 7.7 ShowFileName 同款接线：MessageAction / ChatEvent / ChatEffect / actionsOf 条件 / sheet 标签图标 / ChatRoute 弹窗宿主。
- 编辑器 VM chat 与 profile 各一份（feature 间不互依赖），共用 core/ui 弹窗与 domain 仓储；保存先更新 `LocalIdentityState` 即时生效，DataStore 流随后确认。

## 改动文件

新增：
- `core/domain/.../repository/LocalIdentityRepository.kt`
- `core/datastore/.../DataStoreLocalIdentityRepository.kt`
- `core/ui/.../component/LocalIdentityEditDialog.kt`
- `feature/chat/.../ui/LocalIdentityEditorViewModel.kt`
- `feature/profile/.../ui/LocalIdentityEditorViewModel.kt`
- `STAGE9.6.md`

修改：
- `core/domain/.../model/User.kt`（三个本地字段）
- `core/datastore/.../di/DataStoreModule.kt`（绑定）
- `core/data/.../di/AccountDependencies.kt`（传入仓储）
- `core/data/.../repository/TdlibUserRepository.kt`（应用覆盖）
- `core/ui/.../component/Avatar.kt`（本地头像）
- `feature/chat/.../ui/MessageActionsUiState.kt`、`ChatEvent.kt`、`ChatEffect.kt`、`ChatMessageActions.kt`、`ChatMessageEvents.kt`、`MessageActionsBottomSheet.kt`、`ChatRoute.kt`
- `feature/chat/src/main/res/values/strings.xml`、`values-zh-rCN/strings.xml`
- `feature/chats/.../ui/ChatListItemMapper.kt`（列表标题）
- `feature/profile/.../ui/ProfileScreen.kt`、`ProfileSections.kt`、`ProfileRoute.kt`、`ProfileViewModel.kt`（简介覆盖）
- `feature/profile/src/main/res/values/strings.xml`、`values-zh-rCN/strings.xml`

## 回退

删新增文件并还原上述修改即可；DataStore 中 `local_identity.*` 键残留无害（无代码读取）。

## 真机验收

1. 群里长按他人消息 →「本地编辑信息」→ 改名+选头像+写简介保存 → 气泡头名字/头像立刻变。
2. 对话列表该人私聊行标题与头像同步变；点头像进资料页，名字/头像/简介都是改后的。
3. 杀进程重开仍在；恢复原样后全部还原。
4. 自己消息长按无此项；自己资料页无此行。
5. 换账号槽位互不影响（多账号时）。

## 未验证 / 风险

- **未编译**（本地无 SDK），靠 CI。风险点：Avatar 中 StateFlow 的 collectAsState、编辑器 VM 的 flatMapLatest 链类型、ChatRoute 内 hiltViewModel、弹窗 TextField label 参数。
- 多账号后台通知收集其他账号 users 时，`LocalIdentityState` 可能被非活跃账号覆盖短暂翻转（头像闪一下），单账号无此问题。
- 私聊页顶栏标题走 FR-X20 本地名链路，联系人时可能仍显示真实名（列表/气泡/资料已覆盖）。
- 头像 URI 依赖 persistable 授权，相册原图被删后头像回落占位。
