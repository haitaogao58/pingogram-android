# Stage 5.7 — 本机相册对话壁纸 + Q弹/壁纸模糊接线 + CI 修复

## CI 修复
`ChatScreen.kt` 误加 `import ...layout.calculateTopPadding`：它是 `PaddingValues` 成员函数、无此扩展，CI unresolved。删 import，调用不变（仓内其他文件均无此 import）。

## 对话壁纸设定不了相册照片
根因：Telegram 背景（SetChatBackground）只允许私聊/秘密聊天，`canSetWallpaper` 把群/频道入口整个挡掉；账号页选图要上传 Telegram 才生效。用户在群/频道里根本没有入口。
修：本机相册壁纸覆盖层——
- `GlassSettings.chatWallpaperUris`（chatId→URI，0=所有对话默认），SAF OpenDocument 选图、持久授权、SharedPreferences 持久化，清除回落 Telegram/主题壁纸。
- 壁纸页新增「本机相册壁纸」行（选图/清除，立即生效不上传）；账号页设的是所有对话默认，单聊页设的是仅此对话（优先于默认）。
- 对话菜单壁纸入口对所有对话开放（已删除账号除外）。
- 绘制：`LocalPhotoWallpaperLayer` 与照片壁纸同路（Coil content URI、顶栏模糊版、暗色调暗），气泡折射采样不变；全场景壁纸仍不进对话内部，互不影响。

## Q弹强度没用
接线本身在（GlassSprings 阻尼读 bounce），但按压缩放只有 3%、阻尼下限 0.35，感知不到。修：阻尼下限 0.18；按压缩放随滑杆 3%→10%/5%；设置区加「Q弹预览」玻璃胶囊，点按/滑杆松手即用当前弹簧弹跳，实时可见。

## 壁纸模糊没用
参数在绘制里，但只在 drawWithCache 内读快照，拖动不保证重绘。修：组合期读取订阅、每步新 modifier；降采样因子映射加强（1+0.9×半径），低值也看得出。

## 验收
- 群/频道/私聊菜单→壁纸→从相册选图，立即换、杀进程仍在、清除恢复；账号页默认壁纸对所有对话生效、单聊覆盖优先；全场景壁纸不受影响。
- Q弹拉满点预览胶囊明显过冲弹跳，拉到 0 无过冲；按任意按钮缩放幅度随之变化。
- 壁纸模糊逐档拖动背景实时变糊/变清，无条纹。

## 资料页行复核（用户截图为旧包）
逐行核：简介/公开链接/二维码/添加名称等走 ProfileSections/IdRow/ProfileNoteRow 的 GlassMaterialSegmentedListItem，5.5 后默认 ChatRow tint + Half 真折射、容器色强制透明；App 根提供 backgroundBackdrop 记录层，采样源在位。共享媒体行、陌生人行、生日行同路。无需再改，新包即玻璃。

## 全仓 UI 统一审计（铁标准：全部液态玻璃）
已统一（本轮新改）：
- DemoBanner：Material Surface → GlassMaterialSurface。
- 通话/群通话页根：扁平 surfaceContainer → 全场景壁纸/极光背景。
- 书签卡/书签 sheet、CatchUp 卡/堆叠/回复框/完成卡：扁平 background 容器 → canonicalGlass（窗内 Half，sheet 快照玻璃）。
此前已统一：全部 Material 组件名经 GlassMaterial* 包装层（按钮/卡片/行/chip/开关/滑杆/输入/菜单/sheet/dialog/FAB/顶栏/底栏/snackbar），设置/资料/二级页行 Half，模态快照玻璃，搜索胶囊透明壳内 canonicalGlass。
保留扁平及理由：
- 媒体本身与占位（照片/视频/贴纸/相册格、故事页媒体层）：内容不是 UI 容器。
- 头像与图标圆盘/cookie 形图标底：小面积语义色标识，玻璃化会糊掉图标对比。
- 遮罩 scrim、拖放高亮、未读/徽标色点：功能性半透明层。
- 预览（Preview）文件里的 Surface：不进真机 UI。
- Composer 透明 Surface：玻璃在子组件上，壳本身无色。
