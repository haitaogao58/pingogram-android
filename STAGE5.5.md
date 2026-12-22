# Stage 5.5 — 设置行真折射 + 模态面快照玻璃

用户反馈：「设置页的信息栏就已经是液态玻璃了，但是下面的标签不是」「以及组件内部的菜单也不是液态玻璃」。

## 根因

- 设置行（提醒/收藏夹/专注模式等）走 `SettingsListItem`，外层一层
  `canonicalGlass(Row, Fallback)`、内层 SegmentedListItem 的 `glassRow()`
  又一层 Fallback——双层扁平 tint，壁纸锐利透过、无折射无模糊。账号卡
  tint 更深（Selected）看着像玻璃，行 tint 浅（Row 0.38）看着扁平。
- 菜单/sheet/dialog 是独立窗口，采不到 activity 的记录层，此前全部
  Fallback 扁平 tint（Menu 0.78 / Sheet 0.72 / Dialog 0.82 近不透明）。

## 设置与二级页行：Half 真折射（与对话行同档）

- `glassRow()` 默认改 `GlassTint.ChatRow`（surface 0.16）+
  `GlassSampling.Half`，采样全场景壁纸 backdrop（PingogramApp 的
  backgroundBackdrop），与对话行同一配方、同一档位。
- `GlassMaterialSegmentedListItem` 三个重载新增
  `glassTint/glassSampling` 参数（默认 ChatRow/Half）。
- `SettingsListItem` 去掉外层第二层玻璃，只留内层一层；选中态 tint
  改 Selected。由此覆盖：设置主页全部行、设置子页行、开关行
  （SwitchItem 单独改 Half/ChatRow）、滑杆行容器（SettingsSegment）、
  PageItem、文件夹列表/编辑行（走 SettingsListItem）、账号卡改 Half。
- 顺查统一（走 SegmentedListItem 默认）：资料页信息行、群资料/成员/
  权限/邀请链接等 chatinfo 行、下载行、搜索行、生日行、归档设置行、
  社区行等二级页行，全部 Half 真折射。
- 文字对比度：ChatRow tint 与对话行一致（0.16），对话行已真机验证；
  强光壁纸下次要文字若不够，退路 ChatRow tint 回 0.20，不加边。
- 滚动性能：只有可见行采样，Half 每轴半分辨率（面积约 1/4），与
  对话列表同档；设置页行数远少于对话列表。120Hz 待真机验，掉帧
  退路收窄采样 padding / 滚动降档，不回退扁平。

## 模态面：壁纸快照玻璃（逐类）

独立窗口采不到记录层，改高保真快照：`glassBody` 对 Menu/Sheet/Dialog
tint 在 Fallback 路径先画同一张全场景壁纸（自定义图中心裁切、20dp+
背景模糊滑杆模糊；无壁纸画极光配方同模糊），再叠 canonical
tint/sheen/rim。tint alpha 同步调薄让快照成为本体：Menu 0.78→0.52、
Sheet 0.72→0.48、Dialog 0.82→0.58；sheen 用采样面强度（非弱化档）。

- **下拉/长按菜单**（DropdownMenuGroup，GlassTint.Menu，全仓约 60 处
  调用点自动生效）：快照玻璃，菜单项文字在 tint 之上。
- **底部 sheet**（PingogramBottomSheet，GlassTint.Sheet）：快照玻璃；
  sheet 内容以 `LocalGlassModalSurface` 标记，内部行强制 Fallback
  （坐在 sheet 玻璃上，不从错窗口采样出洞）。
- **对话框**（GlassMaterialAlertDialog/BasicAlertDialog，
  GlassTint.Dialog）：快照玻璃 + 内容模态标记；确认/删除对话框同路。
- **弹窗内小组件**（按钮/chip/行）：Fallback 配方坐在快照玻璃面上，
  与 canonical 同 tint/sheen/rim，不单独采样。
- 未改窗内 overlay：菜单/sheet 的窗内化涉及全仓导航与手势重构，
  快照方案观感与 canonical 一致且零错位风险；真采样留待后续评估。

`LocalGlassModalSurface`：glassBody 见此标记强制 Fallback，防止
Half 行在独立窗口采样错位/挖洞。

## 验收

- 设置页：账号卡与下方每行边缘折射壁纸、色散调大出行边缘彩虹、
  调小消失；子页/开关/滑杆行同款；滚动不掉帧；文字可读。
- 资料页信息行、文件夹行折射同款。
- 长按菜单/下拉菜单/底部 sheet/确认对话框：壁纸模糊透出、rim 高光
  与底栏同款、文字清晰；换壁纸后模态面跟随；无壁纸时极光模糊。
- sheet/dialog 内部行无挖洞、无错位采样。
