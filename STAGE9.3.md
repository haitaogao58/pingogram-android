# Stage 9.3 顶栏遮挡带与圆钮白圈去除

日期：2026-12-25。状态：本地实施完成，未推送、未盯 CI、未编译（本地无 SDK），待真机验收。

## 反馈

特皮截图（对话页顶栏）问「你看看有啥问题」，补充「有一块遮挡」：顶栏横贯一条半透明带盖住壁纸，搜索/刷视频/新建/下载/收藏圆钮一圈白边，与悬浮底栏 canonical 液态玻璃（薄 tint、真折射、零描边）不一致。

## 来源审计

1. **遮挡带（对话页）**：不是顶栏自带背景（MorphTabHeader 无背景），是 `ContentSheet` 的白色薄纱（surface alpha 0.10）——下拉展开时 body 下移，sheet 顶边正好横穿顶栏按钮行，硬边一条带压在壁纸上。
2. **遮挡带（其他页）**：`GlassMaterialTopAppBar` 等镜像统一加 `topBarGlass` 整条玻璃带（GlassTint.TopBar alpha 0.35 + sheen + 底边圆角），每页顶栏都是一块横贯遮挡；`ContentSheet` 默认薄纱（有壁纸时 0.14/0.22）同理在 sheet 顶边留硬边。
3. **圆钮白圈**：按钮本身无显式 border，走 `GlassIconButton` → `canonicalGlassInteractive`；白圈是 canonical 高光 rim（1.5dp 对角渐变）在 36–48dp 小圆盘上整圈满强度绘制，读成描边。悬浮底栏是长胶囊，渐变在两端汇聚、长边弱，所以不显圈。

## 改动

- `core/ui/.../glass/LiquidGlass.kt`（`drawGlassHighlight`）：几何适配新增 disc 规则——短边 ≤56dp、近正方形、大圆角的小圆盘 rim 改 0.6dp 且强度 ×0.4，按钮只剩薄 tint + 真折射、无描边圈。长胶囊（底栏 pill 与选中指示，宽高比 >1.6）不命中，canonical rim 逐字节不变，底栏未动。白边强度滑杆（rimIntensity）仍乘在 rim 上。
- `core/ui/.../glass/GlassMaterial2.kt`（`topBarGlass`）：整条顶栏玻璃带删除，返回原 modifier。所有 GlassMaterial TopAppBar/CenterAligned/TwoRows 镜像页顶栏只留标题与各自玻璃按钮，壁纸连续透出。
- `feature/chats/.../ui/ChatListScreen.kt`：ContentSheet 有壁纸/归档时 color 改 Transparent（原 surface 0.10），无壁纸主列表仍纯色 surface（8.6/8.8 口径不变）。
- `feature/contacts/.../ui/ContactsScreen.kt`：同款 sheet 薄纱 0.10 改 Transparent。
- `core/ui/.../component/ContentSheet.kt`：默认薄纱有全局壁纸时 alpha 0（原浅 0.22/暗 0.14），无壁纸极光下 0.52 可读性薄纱保留；顺带删因此无用的 luminance import。

标题排版、按钮尺寸/功能、文件夹页签、气泡、底栏均未动；未私加任何白边。

## 取舍

- 顶栏文字与按钮直接压壁纸，繁杂壁纸上对比靠按钮自身 tint 与标题字重；与特皮「壁纸完整透出」要求一致。若某页标题读不清，单独给标题加薄纱而不是整条带。
- disc rim 弱化同时作用于其他小圆玻璃（媒体页圆钮、调速圆圈等），观感统一去圈；大圆（>56dp）不变。

## 回退

逐文件回退上述 5 个 .kt 即可，互不依赖：rim 规则、topBarGlass 带、两处 sheet color、ContentSheet 默认 alpha 各自独立。

## 真机验收

1. 对话页顶栏无遮挡块：标题/按钮区壁纸连续，无横贯硬边带（展开与折叠、下拉过程都看）。
2. 搜索/刷视频/新建/头像/下载/收藏圆钮无白圈，仍是液态玻璃（折射壁纸），点按功能正常。
3. 通讯录、设置、聊天内、资料等其他页顶栏无整条玻璃带、无白圈按钮，壁纸连续。
4. 无全局壁纸时对话页仍纯色底、行玻璃不死；暗色模式顶栏无灰带黑印。
5. 悬浮底栏观感与改前一致（rim 未动）。
6. 列表滚动时行从顶栏下穿过，标题/按钮可读。

## 编译风险 / 未验证

- 未编译。风险：`topBarGlass` 的 `colors` 参数现未使用（Kotlin 参数未用仅警告级，detekt 可能报 unused parameter）；disc 判定用 `56.dp.toPx()` 在 DrawScope 内合法。
- 全部真机项未验证，如上。
