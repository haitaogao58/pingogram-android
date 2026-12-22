# Stage 6.0 — 转发选择器 sheet 液态玻璃

用户截图：「转发页的无液态玻璃遍历到了吗」——行半透明扁平、身后聊天内容锐利透出。

## 根因

- 5.5 快照玻璃画在 `ModalBottomSheet` 的 modifier 上，该 modifier 位于
  Material Surface/clip/anchoredDraggable 栈之外，快照不可靠覆盖 sheet
  本体；身后内容可能锐利透出。
- 转发 sheet 内还有一层 stage 2 的 inset `Selected` 薄面板，行又是
  modifier `chatGlass(Selected)` + 包装层 `glassRow` 双层薄 tint，
  叠起来是半透明塑料感而非一块玻璃。消息操作 sheet 同病。

## 修复

- `PingogramBottomSheet`：玻璃本体改画在内容包装 Box 上（单层
  `canonicalGlass(Sheet, Fallback)` 快照：模糊壁纸/极光 + tint/sheen/rim），
  `dragHandle=null`，把手 pill 移进玻璃内。全仓 sheet 自动生效，含同类
  选择器：分享、邀请联系人（InvitePeople）、SwitchInline 选对话、
  搜索发送者、SendAs、回复对话等。
- Sheet tint 0.48→0.58，身后内容模糊不可辨、文字清晰。
- 转发 sheet 去掉 inset 面板；目标行单层玻璃（包装层 glassRow，
  Card/SelectedStrong + Fallback），搜索框 Panel 不变。分享 sheet 共用
  TargetList/ChatSearchField，同步受益。
- 消息操作 sheet 同样去 inset 面板，动作行单层 Card 玻璃。

## 验收

- 转发/分享 sheet：单层快照玻璃，身后聊天不可辨，行/搜索框坐在玻璃上，
  选中行更深，文字清晰；拖拽把手在玻璃内。
- 其他 sheet（邀请/选对话/消息操作）同款；矮 sheet 不被撑满屏。
