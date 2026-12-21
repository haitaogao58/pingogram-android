# Stage 3.9（2026-12-22）审计 bug 全修 + 动效统一时钟 + 玻璃采样分级

stage3.8 真机验收「都还是不行，基本上都没有修复」后，先全仓审计
（动效/玻璃性能/功能构建三路，逐条 file:line），本版按审计清单修
代码可修部分。液态玻璃仍是设计语言：底栏 canonical 参数与观感
不动，悬浮层保留真折射，降级面用 tint+高光边+sheen 保玻璃观感，
不回灰塑料/平胶囊。动效标准不变：线性匀速、整页一体、背景前景
同层同速、返回原路逆向、跟手可打断、返回即时触摸、无空白鬼影。

## 玻璃/性能
- 采样分级落地：真折射只留底栏/顶栏/文件夹/模态/悬浮工具栏/大卡；
  按钮/芯片/设置行/列表内 pill 改带轮廓边的半透明玻璃兜底
  （别名包装默认 sampleBackdrop=false 并暴露参数，逐点分级，
  全仓直用 Glass* 不再靠默认 true）。
- 设置行去双层玻璃；文件夹条真采样面降到胶囊+选中指示器；
  小悬浮圆钮 compactSample 半分辨率采样（padding 分级，
  shader uniform 已核实除以 downscaleFactor 不错位；底栏不降采样）。
- aurora 全应用共享半分辨率 bitmap，拖强度只改 alpha 不重栅格；
  自定义背景共享预渲染、流式降采样解码（上限 1440×3200）、
  失败 Toast 不再静默。
- GlassSlider 单手势方向锁定，纵向滚动不再误改参数；
  页内轮廓边 IN_PAGE_EDGE_ALPHA 0→0.30（底栏像素不变）；
  GlassParams 全字段 clamp；拖 bounce 不再重组动画组件。
- 四条悬浮工具栏统一真折射玻璃容器，内部按钮兜底不嵌套 lens。
- 双 backdrop 记录层评估后不硬合并：页内消费者在记录层内采样
  不绘制，合并须全移 overlay 与转场耦合大；先靠分级+共享 bitmap
  降本，真机帧图确认后再按路由停录/局部条带。

## 动效
- 致命竞态修复：点开对话首帧门内按返回，展开协程单 Job 串行化+
  代次校验，永不重新展开卡死。
- 统一时钟最小侵入版：PageMotion 唯一页面时钟（进300/退260线性）；
  底栏双弹簧改单 Animatable 与带子同速，页签三弹簧合一且转场期
  冻结选中态，键盘错峰/冻结。NavHost progress 不对外暴露，
  全量 Transition Session 暂不做。
- 鬼影：ContentSheet 转场期不透明背衬、落地线性 materialise 回
  玻璃；搜索展开完才抢焦点、返回清焦点藏键盘。
- 返回触摸：底栏与 teardown 解耦返回第一帧滑回，滑出不可点；
  NavHost 转场触摸屏障，cover 路径保持即时可滑。
- 打断按剩余距离缩放匀速；预测返回同一 p 驱动中心带 clip+
  1→0.96 scale；两处漏改旧弹簧改中心折叠。
- 预热补 press/compact 变体并提前到 150ms；首帧门超时自愈。

## 功能/交付
- 占位 api_id 不再静默：CI 缺 Secrets 显眼警告+artifact 标注
  demo-only（构建不挂），parse 识别占位并暴露状态；真值待配 Secrets。
- CI 新增 checks job（build-logic 单测阻塞，ktlint/detekt/单测
  先非阻塞可见），cache key matrix 残留修复；CI 改出 daily 包
  （非 debuggable 日常 120Hz 包，debug 恢复 debuggable）。
- 代理页加跳转到已有 TDLib 代理设置（sing-box 仍未做）；
  硬编码中文文案入资源 en+zh；MemberCluster 死代码删除。

## 未做（待定/待验）
改名/包名/签名、真 api_id Secrets、sing-box 本体、记录层全合并、
SettingsContent 改 LazyColumn（先复验滑不到底）、仅 arm64。

真机验收为准，不宣称已修复：120Hz 帧感与设置滑动到底、浅色
轮廓与文件夹可读性、点对话/返回线性与原路收回、搜索进出无
空白鬼影键盘不错位、首点不卡、底栏观感与 3.8 一致。

## 第二轮补修（姐妹团对着源码审阅，用户授权大胆修、可回退）
- 记录顺序根治：glassContentSource 与 PingogramApp 内容盒交换为
  记录在前、aurora 在内（原顺序 aurora 上屏但采不到，玻璃没感+
  边缘鬼影）；GlassBackdropBackground 双绘单层化，visible=false
  真正生效（记录外 alpha0）。
- 色散分级：底栏 canonical 7 采样不变；compact/小面自动半分辨率
  +3 采样 RGB 程序+封顶；有效色散封顶 1.0（滑杆/持久化兼容）。
- drawGlassSurface 死代码删、edgeAlpha 按采样分流默认；indicator
  与滑杆拇指改 graphicsLayer 平移不再每帧 relayout，indicatorTrail
  真正启用；Lens safeNormalize 修中心 NaN；blur 不再使 compact
  回全分辨率；滑杆 spec 带 bounce key；预热覆盖全部 lens 程序；
  bitmap 缓存锁/LRU/字节预算；自定义背景模糊改降采样烘焙；
  GlassSettings 迁移只写未设键不再覆写用户参数。
- Card 语义 toggleable→clickable；包装层参数全量转发（shape 优先
  生效，按钮变全圆 pill）；Switch 玻璃化且 CheckSwitch 全局出口
  改走玻璃开关；glassRow tint 0.38→0.15、Surface 0.55→0.30
  去灰塑料厚底；FAB/ExtendedFab 与漏网默认 true 三处分级补齐。
- 动效全量统一（除 NavHost 带子 p 的公开 API 卡点外）：单一
  progress 源驱动带子 clip/预测 scale/底栏位移透明度/背衬/页签
  冻结；底栏页签四弹簧合一 lerp(fraction)；预测返回底栏跟手；
  dialog 不再误判 pushed 滑走底栏。
- 回退点：W4 动效有独立补丁 git apply -R；其余逐项 hunk/常量
  回退见 FIXLOG 第二轮。双 backdrop 记录层仍未全合并（两种采样
  场景不同，合并风险大于收益；已单层化+顺序根治降本）。
真机追加验收：alpha0 背景记录下页内玻璃折射是否正常、菜单轮廓
边浓度、按钮全圆 pill 观感、glassRow 变透后次级文字对比、
小面 3 采样色散、底栏 session 交还微移、开对话底栏静止观感。
