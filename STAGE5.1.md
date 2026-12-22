# Stage 5.1 — 有的消息有液体玻璃、有的没有

用户真机反馈：「有的消息有液体玻璃效果有的没有，这是怎么回事」。

## 根因

气泡按 FrameKind 分五条绘制路径（MessageBubble.kt / FrameKind.kt），只有两条走
`chatGlassBubble`（canonicalGlass Half 真折射壁纸 + 消息模糊）：

- **Padded**（文本/文件/音频/语音条/投票/位置/联系人等）：玻璃 ✓
- **Media**（图片/视频/GIF/相册组）：`backgroundAroundMedia` 在媒体周围涂一层
  alpha 0.88 的扁平容器色——无折射、无消息模糊、无高光 rim。**这就是「没有」的那批**，
  而且带说明文字的图片气泡下半截整块扁平，最明显。付费媒体反而走玻璃，更不一致。
- **Bare / Emoji / Shout**：无气泡（贴纸/大 emoji/骰子/圆形视频/纯 emoji/喊话词），
  本来就不该有气泡面，属正常。

另外气泡内/气泡外还有几处扁平表面：回复引用卡与链接预览卡（BlockCard 扁平 tonal）、
圆形视频转录气泡（扁平容器色）、未发送标签（扁平 errorContainer）。

backdrop 方面：ConversationSheet 给消息区提供壁纸专用 backdrop，Padded/Media 同在
其内，不存在某类气泡拿不到 backdrop 回退扁平的问题；无壁纸时采样的是主题色壁纸层，
折射不明显但 rim/sheen 仍在，各类一致。独立窗口（长按浮起菜单等）无 backdrop 时
canonicalGlass 自行回退 Fallback 配方（薄 tint+sheen+rim），观感弱于真折射但仍是玻璃面。

## 逐类清单

| 类型 | 入口 | 修前 | 修后 |
|---|---|---|---|
| 文本/RichMessage | PaddedBubble | 玻璃 | 不变 |
| 文件/音频/语音条 | PaddedBubble | 玻璃 | 不变 |
| 投票/清单/位置/场所/联系人/游戏/发票/故事/抽奖/过期/不支持 | PaddedBubble | 玻璃（内层小卡为内容自身 tonal 点缀） | 不变 |
| 图片/视频/GIF/相册组 | MediaBubble | **扁平容器色** | **已修：整泡 chatGlassBubble** |
| 付费媒体 | MediaBubble | 玻璃 | 不变（与上统一） |
| 贴纸/动画 emoji/骰子/圆形视频 | BareBubble | 无气泡 | 正常无气泡，不变 |
| 纯 emoji（1–3）/喊话词 | Emoji/Shout | 无气泡 | 正常无气泡，不变 |
| 回复引用/链接预览卡 | BlockCard | 扁平 tonal | **已修：canonicalGlass Fallback**（在气泡折射面上，再采样会双透镜彩虹接缝，故 Fallback 配方） |
| 频道签名/浏览量/时间/已编辑 | BubbleMeta（泡内） | 无独立面 | 随气泡玻璃，不变 |
| 无说明媒体/裸内容时间 pill | OverlayMeta | 扁平 mediaOverlay | 保留：压在照片上，采样源是壁纸而非照片，玻璃会透出壁纸像挖洞；mediaOverlay 保可读性 |
| 表情回应徽标 | ReactionBadges | 扁平 tonal+ring | 保留：跨在气泡角与壁纸之间，采样壁纸会与泡面错位 |
| 服务消息/日期 pill/未读 pill | ChatPills chatGlass | 玻璃 | 不变 |
| 通话气泡/输入中气泡 | chatGlassBubble | 玻璃 | 不变 |
| 圆形视频转录 | VideoNoteTranscript | 扁平容器色 | **已修：chatGlass Half** |
| 未发送标签 | NotSentLabel | 扁平 errorContainer | **已修：chatGlass Error tint Half** |
| Bot 键盘/评论按钮/建议帖卡 | GlassMaterial 镜像 | 玻璃（Fallback 档） | 不变 |
| 发送者名/转发来源 | BubbleHeader | 无独立面 | 随气泡玻璃，不变 |

## 改动

- `MessageBubble.kt`：MediaBubble 全类型统一 `chatGlassBubble(style.tint, shape)`，
  删 coversItsPlace 分支。媒体区由媒体覆盖，顶栏（名字/转发/引用）、说明文字区、
  底部信息区与整圈 rim 都是玻璃本体。代价：玻璃在媒体下也采样（Half 档，与
  Padded 同档）；进查看器转场时媒体原位露出玻璃面而非空白。
- `MediaPlacement.kt`：删无引用的 `backgroundAroundMedia`/`partsAround`。
- `BubbleParts.kt`：BlockCard 改 canonicalGlass Fallback（GlassTint.Card）。
- `transcription/TranscriptViews.kt`：转录气泡改 chatGlass Half。
- `BubbleMeta.kt`：未发送标签改 chatGlass Error Half。
- 顺带修 5.0 CI：`SingBoxCore.kt` DNS 回调 ctx 安全调用（54/58 行 Unsafe call）。

## 验收

- 图片/视频/GIF/相册（带与不带说明文字）气泡边缘、说明区折射壁纸与文本气泡一致，
  消息模糊滑杆对媒体气泡说明区同样生效；色散调大边缘出彩虹、调小消失。
- 回复引用/链接预览卡有玻璃 sheen 与 rim，不再是扁平色块，无彩虹接缝。
- 贴纸/大 emoji/圆形视频仍无气泡（正常）；其时间 pill 仍为深色 overlay。
- 转录气泡、未发送标签为玻璃面。
- 滚动媒体多的对话不掉帧（媒体气泡新增 Half 采样）；进图片查看器转场无闪白。
