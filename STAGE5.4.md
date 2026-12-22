# Stage 5.4 — 表情页签方形底 + 搜索选中标签消失

用户看截图补充（5.3 修复不够）：表情面板选中页签是正方形包裹椭圆；搜索页标签选中哪个哪个消失。

## 根因与修复

1. **表情页签方形包椭圆**：页签传的是 ButtonGroupDefaults connected leading/middle/trailing 形状——静止态方角、选中态 morph 成全椭圆，于是选中页签成了椭圆套在方形底里（玻璃包装层画的是全胶囊，两形状打架）。改 ToggleButtonShapes 的 shape/pressedShape/checkedShape 全为 CircleShape 胶囊，与玻璃层同形；选中/未选中/按下都是同一胶囊，玻璃一层，无方形底。文字色沿用 5.3 显式 onSurfaceVariant/onSurface。
2. **搜索选中标签消失**：PrimaryScrollableTabRow 的 indicator 绘制在标签上层，5.3 改 Fallback 只去掉了透镜抹字，tint 胶囊仍盖在选中文字上。5.4 取消 indicator 槽，选中胶囊改走 Tab 自身 modifier 背景（chatsGlass Selected/Fallback，内缩 6dp），结构上必然在标签下层；文字颜色显式写死选中 onSurface、未选中 onSurfaceVariant，不许白字/透明。代价：胶囊不再随 pager 滑动，切换时步进出现。随之删除 indicatorSpan/IndicatorSpan/测试 tag 等无用代码。

## 验收

- 表情/贴纸/GIF 三页签任意选中态都是单层胶囊，无方形底、无双轮廓，选中文字可读。
- 搜索页逐个点选页签，选中标签文字始终清晰在胶囊之上，未选中同样可读；滑动 pager 标签不消失。

## 风险

- 本地无 Java 未编译，靠 CI；ToggleButtonShapes 三参构造与仓内 FolderChips 先例一致，Tab modifier 背景为常规用法。
- 搜索胶囊步进而非滑动，若用户要滑动感，后续可做自定义行把指示层放标签下层再恢复。
