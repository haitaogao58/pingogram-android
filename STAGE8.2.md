# Stage 8.2 — 共享媒体液态玻璃滑动条 + 照片/视频筛选

本地无 Java/Android SDK：未编译、未真机验证，靠 CI + 真机验收。只改本地源码，未推送。

特皮 2026-12-24 15:31 截图（群共享媒体「照片和视频」网格），原话：
对了这个媒体界面右边要设置一个液态玻璃滑动条，要不然有的群里面下面
很多东西得翻好久好久，弄一个滑动条液态玻璃材质，然后点击照片和视频
可以弹出一个液态玻璃材质的选项，内容是筛选视频或者图片。

## 做了什么

### 右侧液态玻璃快速滑动条

新增 `SharedMediaScrollbar`，挂在三个宿主网格的右缘：私聊资料页
（ProfileScreen）、群/频道资料页（ChatInfoScreen）、双栏媒体窗格
（ProfilePanes）。共享媒体本就嵌在资料页同一个 LazyGrid 里、媒体项在
网格末尾，滑动条按媒体区估算起始下标，只在媒体范围内滚动，拖到顶回
媒体顶部而不是资料页顶部。

- 玻璃滑轨 + 玻璃滑块，均为 canonicalGlass（薄 tint、真折射、零描边，
  滑块 SelectedStrong、滑轨 Surface，Half 采样），未私加白边，未动底栏。
- 不拖时半透明低调（alpha 0.35），网格滚动或拖动时全显。
- 拖动或点按滑轨即跳转到该比例位置；滑块大小与位置按 TDLib 的
  totalCount（含未加载页）计算，分页加载中比例不跳变失控。
  totalCount 此前仓库层已有、本版透传到 UI 状态。
- 拖到底部（≥98%）触发续载并在按住期间持续跟随新页下潜
  （每 350ms 重新请求 LoadMore 并滚到新末尾，ViewModel 侧有
  isLoading/endReached 守卫，不会重复请求），长列表不用反复拖。
- 拖动时滑块左侧出液态玻璃位置胶囊：当前可见首个媒体项的日期 +
  在整个页签中的百分比（按 totalCount 算）；无媒体项可见时只显示百分比。
- 页签条目少于 24 条时不显示；动态（Stories）页签选中时不显示。
- 适用于全部页签：照片和视频网格、文件/链接/语音/音乐/GIF 列表。
  触摸条宽 28dp，滑轨 6dp、滑块 12dp 宽、最小高 36dp，拖动开始震动。

### 「照片和视频」筛选

点「照片和视频」页签弹出液态玻璃筛选菜单（霜化 canonicalGlass
GlassTint.Menu，同 7.9 长按菜单形制）：全部 / 仅视频 / 仅图片，
当前项玻璃高亮（GlassTint.Selected）+ 对勾 + 强调字重。

- 筛选走 TDLib 服务端 filter，不做本地过滤：domain 新增
  `SharedMediaKind.Photos` / `Videos`，仓库映射
  `searchMessagesFilterPhoto` / `searchMessagesFilterVideo`，
  `isOf` 同步收窄。每个筛选是独立页签缓存，分页续载、nextFromMessageId
  与筛选一致，切回已加载的筛选即时显示。
- 筛选生效时页签文案为「照片和视频 · 视频」/「照片和视频 · 图片」，
  再点页签可改回全部。筛选选择随页签一起持久化（savedStateHandle
  存 kind 名，新枚举名自动兼容）。
- 空状态文案区分：仅视频无结果「没有视频」、仅图片「没有图片」。
- 长按菜单（7.9）、短按打开查看器/进对话/开链接均不回归：
  筛选只换数据源 kind，item 映射与动作路径未动。

## 改动文件（13）

- `core/domain/.../model/SharedMedia.kt`（新增 Photos/Videos kind）
- `core/data/.../repository/TdlibSharedMediaRepository.kt`
  （Photo/Video filter 映射、isOf 收窄）
- `feature/profile/.../ui/SharedMediaUiState.kt`
  （Items 新增 totalCount，带默认值）
- `feature/profile/.../ui/ProfileSharedMedia.kt`
  （Tab 保存并透传 totalCount）
- `feature/profile/.../ui/SharedMediaTabs.kt`
  （页签点击弹筛选菜单、筛选文案、选中映射）
- `feature/profile/.../ui/SharedMediaScrollbar.kt`（新，滑动条）
- `feature/profile/.../ui/SharedMediaStates.kt`（筛选空状态文案）
- `feature/profile/.../ui/ProfileScreen.kt`（挂滑动条）
- `feature/profile/.../ui/ProfilePanes.kt`（挂滑动条）
- `feature/profile/.../chatinfo/ChatInfoScreen.kt`（挂滑动条）
- `feature/profile/src/main/res/values{,-zh-rCN}/strings.xml`
  （筛选三项、页签后缀、空状态、滑动条无障碍，各 8 条）
- `STAGE8.2.md`（本文件）

## 回退点

- 删三个宿主的 SharedMediaScrollbar 挂载即回无滑动条；
  SharedMediaScrollbar.kt 可整删，Items.totalCount 可留（无副作用）。
- 页签 onCheckedChange 恢复直接 select、删 PhotosFilterMenu，
  即回点击直接切换；domain Photos/Videos 与仓库映射可留，
  无入口即不触发。已持久化的 Photos/Videos 选择在回退后
  会落到未知页签，需一并把 savedState 的 kind 映射回
  PhotosAndVideos（mediaKindOf/entries 查找处）。

## 真机验收

1. 进媒体很多的群资料页共享媒体：右缘有玻璃滑动条，静止半透明、
   滚动时全显；拖滑块快速翻到接近底部，位置胶囊显示日期和百分比；
   按住底部持续下潜续载，不用反复拖；拖回顶部回到媒体顶部。
2. 文件/链接/语音/音乐/GIF 页签同样可拖；条目少的页签不显示滑动条；
   动态页签不显示。
3. 点「照片和视频」弹玻璃筛选菜单：选仅视频网格全是视频、页签变
   「照片和视频 · 视频」；选仅图片全是图片；再点改回全部恢复混合；
   筛选后下滑分页续载仍是对应类型；当前项高亮带对勾。
4. 筛选后长按出菜单（在对话中显示/完整文件名）、短按开查看器不回归；
   无视频/无图片的会话筛选后空状态文案正确。
5. 私聊资料页、群/频道资料页、双栏（平板/折叠）媒体窗格都验一遍；
   滑动条不挡右侧一列媒体的点按（触摸条 28dp 贴右缘）。
6. 7.3 转圈守卫、7.5 吐司守卫、7.7 空窗口、7.8 刷视频/引用跳转、
   7.9 长按菜单、8.0 清屏调速、8.1 下载取消、保活不回归。

## 编译风险 / 未验证

未编译。自查：改动 .kt 重复 import 无、括号平衡全过、新增行
≤120 列（SharedMediaTabs 一处 144 列为既有行）、无新增冗余判空、
strings XML 解析通过。

风险：`awaitEachGesture`/`awaitFirstDown` 手势写法与
`scrollToItem` 并发取消的真机手感未实测；ButtonGroup 内给页签
套 Box 锚定菜单的测量与 animateWidth 共存未实测；
DropdownMenuItem 的 trailingIcon 参数照 Material3 标准签名；
`SearchMessagesFilterPhoto/Video` 类名在 demo 搜索里有先例；
totalCount 为 TDLib 估算值，百分比与滑块比例为近似；
detekt/ktlint 格式。

未验证：全部真机项；媒体区起始下标为估算（媒体项恒在网格末尾、
加载/失败行占一位），若宿主以后在媒体后加内容需同步；
拖动中分页落地时滑块位置的平滑度；右缘 28dp 触摸条与
最右列媒体点按的实际冲突范围。
