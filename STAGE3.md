# Stage 3（2026-12-21）

念海 stage2.6 验收：「效果可以了，够到门槛了」。本版逐条处理其清单，并执行宗旨
「所有组件都要用上玻璃的效果不管是什么组件，全局」。

1. 对话标签恢复：stage2.6 悬浮改造时 ChatsFolderBar 组合调用被丢，只剩定义；已加回
   记录层 sibling 采样悬浮文件夹条。
2. 回到底部八边形：Material Button Expressive morph 形状叠圆玻璃裁剪所致；改
   GlassButton 正圆（无未读）/胶囊（未读计数），去 elevation。
3. 聊天三点菜单：两块裂开面板合并为单块玻璃面板，tint surface@0.78 保可读，
   破坏性项前加分隔线保留红字。独立窗口采样不到 backdrop，半透明玻璃兜底
   （sampleBackdrop=false）标注。
4. 投票面板：PingogramBottomSheet 中央玻璃化（全部 68 处 sheet 受益，独立窗口
   半透明兜底）；投票「显示更多/重试」改 GlassButton；中文随翻译补齐。
   群组信息：ActionPill（静音/发起语音聊天/离开等）改 GlassButton 玻璃胶囊，
   信息行容器半透明，中文补齐。
5. 翻译：全模块 values 可译条目 5295，zh 5295，覆盖率 100%（translatable=false
   与专有名词除外）。含 feature/chat 分文件 strings_*.xml 479 条。
6. 通讯录：PullRevealState 提升 core/ui 与对话页共用；静止小标题、下滑同一标题
   morph 变大；邀请/我的二维码/扫一扫下拉才出现；删「当前在线」标题文字（绿点
   表示在线）。
7. miuix：引入 miuix-ui/miuix-preference 0.9.5-rc06（与 miuix-blur 同版），
   MiuixTheme 与 MaterialTheme 共存于 PingogramTheme；设置 SwitchItem→miuix
   SwitchPreference、PageItem→ArrowPreference，均叠 liquidGlass 同一份
   GlassParams 滑杆；CheckSwitch 全局换 miuix Switch；SettingsListItem 全行玻璃。
   玻璃参数滑杆保留 GlassSlider。miuix 颜色暂不跟随 app palette/动态色/AMOLED，
   后续手工映射。
8. 全局玻璃中央收口：BottomSheet（全部 sheet）、ConfirmationDialog/
   DeleteChatDialog（玻璃钮+半透明容器）、全部 AlertDialog 半透明容器（47 处）、
   全部 DropdownMenuGroup 玻璃面板（43 处，独立窗口兜底）、设置行、profile 行、
   开关。长尾 Material Button/TextButton/IconButton 调用点仍有存量（见
   GLASS_AUDIT.md），后续阶段继续收口，不宣称全部完成。
9. CI 精简：ci.yml 只跑 debug apk job（私有仓 Actions 分钟额度）；其余 workflow
   均为手动触发/标签触发。双仓库并行：私有仓 liquid-glass-telegram 为主开发仓，
   旧 fork pingogram-android 同步同一提交保留，功能全部完成后再舍弃 fork。

待真机截图验收，不宣称效果达标。
