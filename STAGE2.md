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
