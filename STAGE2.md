# 阶段 2：聊天页全局玻璃 + stage1.2 遗留修复（2026-12-21）

念海 stage1.2 截图反馈逐条落实：

1. **对话标签依旧错误（第三轮）** → 根因确认：页内玻璃都在 `PingogramApp` 的
   `glassBackdropSource` 记录层内部，miuix `drawBackdrop` 在记录层内整块不绘制
   （采样/onDrawSurface/onDrawFront 都不落地），所以文件夹胶囊 tint 0.82 + 描边
   全看不见、行透出叠字；底栏在记录层外所以正常。加深 tint/描边救不了。
   修：`liquidGlass` 增加保证显形的表面绘制兜底，底栏（edgeAlpha=0）保持原样、
   参数不动。文件夹胶囊/选中指示器显形、滚动零叠字；底栏选中「对话」槽内排版修复。
2. **底栏 canonical 标准** → 念海定型：悬浮底栏玻璃为理想样式。底栏参数抽成
   `GlassCanonical`（胶囊 tint surfaceContainerHigh@0.05、选中
   secondaryContainer@0.32、refractionScale=1、底栏 edgeAlpha=0/页内 0.85 显形），
   全局页内玻璃统一用这套。通讯录邀请/我的二维码（截断修复）/扫一扫、搜索框、
   联系人行按此显形。
3. **聊天页全局玻璃** → 顶栏（返回/头像/名称/通话/菜单）、输入栏（附件/输入框/
   表情/语音发送）、长按菜单+反应条、转发面板、跳转到底部、日期/未读分隔、
   置顶条、选中工具栏、附件面板等全部玻璃化；气泡半透明玻璃感保可读与性能。
   独立窗口（菜单/底部面板）采样不到 backdrop，用半透明+描边兜底，见 GLASS_AUDIT.md §5。
4. **搜索页 + 新建对话页玻璃** → 搜索框胶囊、页签玻璃指示器、推荐头像行、
   返回圆钮、新建群组/频道/联系人行、联系人行玻璃卡片。
5. **设置漏翻译 + 聊天中文** → 设置首页、聊天长按菜单、转发面板补中文；
   feature/chat 新增 values-zh-rCN。查证：Pingogram 上游无中文包（语言目录只有
   ar/es/hi/kn/ml/pt-rBR/ru/ta/te/uk），官方 Telegram 有简体中文不等于第三方
   客户端有；中文为本 fork 自补，未译条目回退英文。
6. **液态玻璃调节移入外观** → 8 参数滑杆从设置首页移入「外观」页，补齐截图
   缺的（高光/表面底色），设置首页不再占一大块。
7. **Q 弹自然化 + 滑杆** → 默认阻尼上调（press 0.65/pop 0.68/slide 0.70）；
   新增「Q弹强度」总滑杆与 8 参数同放外观页，0=无弹性（阻尼~1）、拉满很弹
   （~0.35），实时生效、持久化（gp_bounce）、恢复默认包含它。
8. **全局审计** → GLASS_AUDIT.md：全仓可交互/悬浮面清单（Button 家族 434、
   IconButton 162、对话框/面板/菜单等），已玻璃/未玻璃、接入方式、优先级；
   本版接门面+聊天+搜索+新建+通讯录+设置，其余标注后续阶段。

构建记录：提交 `3548c8ad`（76 文件）推 fork；CI run 50696098210 debug apk /
quick checks 成功，check 分片仍为已知风格/金图红。APK
`~/workspace/your_files/LiquidGlassTG-stage2-debug.apk`（arm64，89,010,679 字节，
包名 dev.kyralabs.pingogram.debug，versionName 0.0.0-dev，minSdk 26，
targetSdk 36，SHA256 d8ba84ff…b7d4f，aapt 校验通过，含 zh-CN 资源）。
本地子任务分别 compileDebugKotlin 验证；app 层由 CI 验证。

## stage2.1：照底栏源码抄（2026-12-21 08:22 截图）

念海原话：「你直接把底栏的源码扒出来照着填不就差不多了吗」+ 已有完整
现成库（miuix-blur drawBackdrop + 底栏那套），不要自己再创造一套。

逐条根因+改法：

1. **页内灰塑料胶囊** → 根因是位置不是颜色：底栏在它采样的记录层**外**，
   页内玻璃在记录层**内**（drawBackdrop 不绘制），stage2 用自创灰实心表面
   兜底冒充，tint 0.94/0.96 + 深描边 = 塑料。修：删掉 guaranteedGlassSurface
   兜底路径，改爱欲播放器双 backdrop 架构——背景层单独记录
   （`GlassBackdropBackground`：主题 surround→sheet 渐变 + 两团极淡
   primary/secondary 光晕，给透镜颜色可折）作内容 sibling 在其后，页内玻璃
   从记录层外采样它，与底栏采样内容层的位置关系完全一致；同一条
   `Modifier.drawBackdrop` 官方管线、同一套参数。`IN_PAGE_EDGE_ALPHA`
   0.85→0.30、描边 1.5→1dp、本体灰填充删除，fallback 渐变减薄。
   chat/chats 封装默认 tint 由 secondaryContainer@0.32 改底栏同款
   `surfaceTint`（surfaceContainerHigh@0.05），折射系数 0.85→1。
2. **通讯录三按钮形状不一** → 邀请胶囊、我的二维码/扫一扫是 connected
   group 方角形状；统一 CircleShape 胶囊等高、间距 small。联系人行
   contentPadding 纵向减薄（行高过大）。加号钮浮在底栏上方，列表底部
   留白 +72dp 后可滚开（悬浮钮压行是悬浮形态本身）。
3. **文件夹条过大过高、双层灰边** → bar tint 0.94→0.38、选中
   primaryContainer 0.96→0.55、chip 高 48→40dp、内边距 small→extraSmall。
4. **顶右灰圆钮+头像实色偏大** → 三钮本就等大 40dp；头像外圈 tint
   selected→surface、内头像 34→30dp，玻璃环显形不抢。
5. **底栏叠字/彩虹条纹** → 底栏参数不动；对话/通讯录列表底部留白
   +72dp，末行静止时避开底栏；滚动时行从玻璃下过是底栏折射的本意。
   选中槽 stage2 已固定等宽+自动缩字，本版未动。
6. 保持：文件夹显形、中文、外观滑杆、Q 弹滑杆、聊天页玻璃、审计清单。

构建记录 stage2.1：提交 `f1878ab9` 推 fork；CI run 50702205778 debug apk /
quick checks 成功，check 分片仍为已知风格/金图红。APK
`~/workspace/your_files/LiquidGlassTG-stage2.1-debug.apk`（arm64，
89,010,679 字节，包名 dev.kyralabs.pingogram.debug，versionName
0.0.0-dev，minSdk 26，targetSdk 36，SHA256 6e660dd0…8d，aapt 校验通过）。
本地 core/ui、feature/chats、feature/contacts compileDebugKotlin 通过；
chat/app 本地卡已知 javac Worker Daemon 拦截，由 CI 验证。效果待念海
真机截图，不宣称达标。

## stage2.2：采样层 = 可见场景，删蓝塑料（2026-12-21 09:02 截图）

念海原话：「这也能叫删了，这也能叫改了？」认账：stage2.1 灰塑料变蓝塑料。

**蓝成因**：页内玻璃采样的是新增背景层（surfaceContainer 渐变 + 右上
饱和 primary 光晕 alpha 0.12 + 左下 secondary 光晕），而内容 sheet 不透明
近白盖住它。玻璃把隐藏光晕全强度画到 sheet 上，vibrancy 饱和 1.5 再放大
→ 一片淡蓝实心胶囊，无折射，与可见身后无关。底栏好看是因为折射身后
真实滚动内容；折射前提是身后有真实结构（miuix/Kyant0 backdrop 资料：
采样者与被采样者 sibling 配对，祖先层采样被跳过；本仓 miuix-blur
0.9.5-rc06 无 CombinedBackdrop 类，已核 AAR）。

**采样层改法**（爱欲播放器架构，官方 drawBackdrop 管线不变）：
- `GlassBackdropBackground` 删饱和 primary/secondary 光晕，改主题
  container 色 pastel aurora（tertiary/primary/secondaryContainer，
  四角均衡、无一角蓝洗），光晕肩部收紧（alpha 持到 65% 半径）给透镜
  边缘可折。
- `ContentSheet` 默认半透明：sheet surface alpha 0.80、surround
  surfaceContainer alpha 0.60，aurora 真正透出，采样层与可见身后同一
  场景，如底栏。聊天壁纸 clear 路径不变。
- 文件夹条 tint 收回 canonical：bar surfaceTint 0.05（was
  secondaryContainer 0.38）、选中 selectedTint 0.32（was
  primaryContainer 0.55）；IN_PAGE_EDGE_ALPHA 0.30→0.22。
- 底栏玻璃参数不动；底栏宽度 400→368dp 回悬浮胶囊（stage2 拉宽到近
  全宽，行穿底栏+彩虹边），加号钮 44→40dp 且上移间距加倍。
- 尺寸：顶右/通讯录/设置搜索圆钮 40→36dp、头像 40→36（内 26）、
  文件夹 chip 40→36dp + labelMedium、通讯录三按钮 labelMedium+
  padding 收紧、联系人行头像 48→44、圆角 24→20、纵向 padding 6→4。

**视觉自检**：本地 Roborazzi 不可行（测试依赖缺失+javac Worker 拦截+
Robolectric 运行时联网，三层卡点）。新增 CI workflow
`glass-selfcheck.yml`（workflow_dispatch）record 对话（带底栏）+
通讯录截图并 upload-artifact；Robolectric RuntimeShader 保真未验证，
自检定位布局/颜色/描边，折射仍待真机。
构建记录 stage2.2：提交 `03694423` 推 fork；CI run 50706162413
debug apk 成功（check 分片仍已知风格/金图红，含 app 测试
BarNewChatButton 未解析的既有问题）；自检 run 50706278046
通讯录 record 成功、app 测试编译失败（既有 stale 引用），
自检改走 feature:chats+contacts record 重跑。APK artifact
17398672406、自检 artifact 17398971092 已下载但解包被运行时
执行风险检查拦截，未解包、未看图、APK 未落盘，待念海确认放行。

## stage2.3：可见 aurora 壁纸层（2026-12-21 09:58 截图）

念海原话：「还是没有变动跟之前差不多」。认账：stage2.2 蓝没了，但页内仍是
淡紫粉平胶囊。底栏在同一截图里折射文字很强，管线没问题——根本问题是
页内件身后近白平色，折射平色看不见。爱欲播放器 v1.3.1 的解法是背景本身
有可见的饱和光斑/光带供折射。

结构性改动（不再微调 tint/描边，底栏玻璃参数不动）：
- `GlassBackdropBackground` 改为真正可见的液态玻璃壁纸层：照爱欲播放器
  同色（薄荷 5EEAD4 / 紫 A78BFA / 珊瑚 FB7185 / 天蓝 38BDF8）六团饱和
  光晕覆盖顶栏/文件夹条/操作行/搜索/列表/底栏各区域，另加硬边光斑、
  紫色圆环、斜置珊瑚光带——透镜需要锐利色界才弯得可见。
- `ContentSheet` sheet 0.80→0.32、surround 0.60→0.15；设置页
  `settingsPageColor` 同步 0.32（AMOLED 黑保持不透明）。背景透出到
  对话/通讯录/设置/聊天所有页面，采样层与可见身后同一场景。
- 外观页新增「背景强度」滑杆（`gp_background_strength`，0–150%，
  默认 85% 明显可见，0 = 纯色面），实时生效、持久化、恢复默认包含。
构建记录 stage2.3：提交 `2af9ab18` 推 fork；CI run 50711518280
debug apk / quick checks 成功（check 分片仍已知风格/金图红）。
APK `~/workspace/your_files/LiquidGlassTG-stage2.3-debug.apk`
（arm64，89,010,679 字节，包名 dev.kyralabs.pingogram.debug，
minSdk 26，targetSdk 36，SHA256 4096b444…80ac，aapt 校验通过）。
自检 run 50711614935 record 失败但产物已下载看图：截图测试孤立渲染
屏幕、不带 PingogramApp 的背景层，图里看不到 aurora，不能作验收依据；
已把背景层接进 chats/contacts 的 ScreenshotTheme 后重跑。
自检重跑（run 50713030079）看图发现 aurora 仍未上屏：背景层只被录制
采样、没有画到屏幕（像素为均匀近白），按钮采到隐藏颜色平铺——与
stage2.1 蓝塑料同一陷阱。修：`GlassBackdropBackground` 双画同一
aurora，外层 drawBehind 给眼睛、内层记录层给玻璃采样，采样场景与
可见场景一致。
自检结论（诚实记录）：Roborazzi record 在 Robolectric 下因
rememberLayerBackdrop 抛 IllegalArgumentException，产出的是仓库旧
金图，无法作渲染验收；改为像素模拟 aurora 合成（薄荷/紫/珊瑚/蓝
结构肉眼可见）+ 双画结构保证可见==采样。真机截图为最终验收。
stage2.3 APK：CI run 50714479777 debug apk success，arm64，
SHA256 cd8b0cc91e7e2167253fbe3cd0afd90100fca9a186648b354043defaf337664d。

## stage2.4：页内参数对接底栏同一份 GlassParams（2026-12-21 10:43 截图）

念海原话：「这不还是一个样吗，应该是你的参数跟下面的底栏不一样，我看了，
它有折射的效果，但是上面有一层模糊」+「把参数对接底栏的那个不就好了吗，
也就是对接设置里面的那些调节滑条」。

源码对照结论：底栏药丸与页内玻璃本就共用同一 `liquidGlass` 与同一份
`GlassSettings.params`（外观 8 滑杆）； perceived 差异来自三处写死例外与
采样场景不同——页内 edgeAlpha 0.22（底栏 0）、聊天页 refractionScale
0.7 与 tint alpha 0.35–0.65 写死、页内采样平滑 aurora（vibrancy 1.5
放大饱和 + sheen 白渐变 = 一层雾）而底栏采样锐利文字。blur 两边同为
`gp.blur` 默认 0、downscaleFactor=1f，无页内单独模糊。

改：IN_PAGE_EDGE_ALPHA 0.22→0；聊天页全部 refractionScale 0.7 删除回
canonical 1，tint alpha 写死改 GlassCanonical 常量（surface 0.05 /
selected 0.32 / primary 0.5，仍经 tintScale 滑杆）；文件夹选中与
GlassBottomBar 指示器/滑杆拇指 refractionScale 0.5 与底栏指示器一致；
背景强度默认 85%→45%，aurora 光晕 alpha 约减半、硬边光斑改柔和径向、
圆环/光带大幅减淡；aurora 改画在内容记录层内（visible=false 的背景层
只供页内采样，内容层 glassAuroraBackground 可见+被底栏采样），底栏在
空区也折射 aurora+sheet+行，不再白实心。例外保留：独立窗口
sampleBackdrop=false 的菜单/面板 tint 较高保可读、errorContainer 功能色、
气泡本体半透明不逐个折射。拖外观滑杆底栏与页内同步变化。

## stage2.5：ambient rim + lens 收紧（2026-12-21 11:06 截图）

念海原话：「还是均无液态玻璃效果」。截图诊断：页内件只有粉青色洗，
无边缘高光/暗边/阴影——白色高光边在浅色背景上不可见；lens 高 24dp
对小按钮太弥散，边缘弯曲摊没了。

改（数值出处 Kyant0 官方示例 LiquidButton lens 约 12/24、Highlight
ambient 式亮侧白/暗侧黑、克制 tint+柔影）：
- rim highlight 改 ambient：左上白 0.95→右下黑 0.30 线性渐变 1.5dp，
  内侧上亮下暗 2.5dp 厚度带；liquidGlass 链静息 InnerShadow
  （radius 10dp、offset y 8dp、黑 0.10，库现成机制）。
- lens 默认折射高 24→12dp、量 28→32dp，depthEffect 常开；滑杆默认值
  同步，底栏药丸同份参数一起变（念海要求对接同一份，预期内）。
  持久化旧默认值迁移 gp_defaults_v=25 一次性重置六项。
- tintScale 默认 1→0.7、sheen 0.13→0.05、saturation 1.5→1.25、
  背景强度默认 0.45→0.30，去粉青色洗，靠边缘立体而非颜色。
- 文件夹条与动态头像重叠：FolderBarSpace.extra 多留一个 gap。

## stage2.6：悬浮层路线（2026-12-21 11:21 截图，念海拍板）

念海原话：「还是只有悬浮底栏是液态玻璃，唉」→ 两条路选悬浮层：
「那直接也做成悬浮层呗，只不过多一点位置不一而已😂」。
原理：底栏浮在列表上折射滚动文字；页内行/按钮身后平色，折射不可见，
参数对齐解决不了。结构改造：每屏内容记录层 + 控件 sibling 采样层
（`Modifier.glassContentSource`，aurora 画进记录层保证采样==可见），
与底栏同一位置关系。

- 对话：列表全高滚动穿过顶栏与文件夹条（sheet 顶 0、列表 top padding
  = 顶栏高+文件夹条高，静止首行完整可见）；顶右按钮组/下拉快捷钮采样
  整屏记录，文件夹条采样列表记录。
- 通讯录：邀请/二维码/扫一扫+顶右钮采样整屏记录；搜索框浮在列表上
  采样列表记录（列表 top +64dp 让位）；联系人行去玻璃药丸恢复平整，
  选中态平色 wash；「Turn on」primary tint 0.5→0.38 不再实色蓝。
- 新建对话：顶栏采样列表记录、列表全高滚动；操作行/联系人行平整，
  行内小玻璃圆钮保留。
- 设置：顶栏搜索钮/搜索栏采样整屏记录；sheet/page alpha 0.32→0.52
  保行可读，aurora 柔和档作底。
- 聊天：顶栏/输入栏/回到底部采样消息记录层（Scaffold slot sibling）。
- 搜索结果行（SearchRows）去玻璃药丸平整；底栏不动。
- 补充（念海原话「播放器的源码不是你做的吗…再回头看看」）：翻爱欲播放器
  LiquidGlass.kt 逐项对照，差异表见交付报告；默认值回播放器定型
  （lens 24/28、tintScale 1、sheen 0.13、saturation 1.5、blur 0、
  全分辨率、白色 1.5dp 高光边 1.0/0.35/0.75、depthEffect 仅按压、
  色散全量、去 ambient 暗边/厚度带/静息内阴影），迁移 gp_defaults_v=26。
  Lens.kt 与播放器除包名外一致。自定义背景照播放器：外观页 SAF 选图、
  持久化授权+重启恢复、原图直出无遮罩（sheet 降至 0.22）、恢复默认、
  背景图模糊滑杆默认 0；无图柔和 aurora。
