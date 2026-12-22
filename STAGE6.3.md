# Stage 6.3 — Snackbar/Toast 全仓统一液态玻璃小胶囊

用户截图：底部「已投票：踢人」提示是整宽大黑条压住投票按钮，与转发提示同病。

## 排查
- 全仓无 `Toast.makeText`、无直用 Material `SnackbarHost`/`Snackbar`（49 处 Host 全走包装层 `GlassMaterialSnackbarHost`）。
- 聊天页 Host 默认渲染在 Stage 5.3 已改居中玻璃胶囊，bot 回调提示（`ChatBotButtons.show` → `BotButtonEffect.Answer` → 聊天 SnackbarHost）走这条；截图为旧包。
- 残留大黑条入口：`GlassMaterialSnackbar` 两个重载（content 版与 SnackbarData 版）仍默认 `GlassTint.Inverse`（inverseSurface alpha 0.82）、16dp 圆角、整宽。`AppLinks` 的 shell 提示正是走 data 版渲染。

## 修复（GlassMaterial2.kt）
- 抽共享 `GlassToastPill` + `Modifier.toastPillGlass()`：居中、水平内缩 24dp、最大宽 420dp 包裹文字、50% 胶囊形、`canonicalGlass(Surface, Half)` 真折射、onSurface 文字、primary 动作色。
- 三个入口统一：`GlassMaterialSnackbarHost` 默认渲染、content 版、data 版。调用方传入的 modifier（如 AppLinks 的 insets padding）落在外层居中容器，语义不变。
- 自动消失沿用 Snackbar 自身 duration（Short/Long）；带动作的 Indefinite（如链接取消）保留动作但同为胶囊。
- 保留：PlainTooltip 的 Inverse 小提示（非 toast，尺寸小、贴锚点），未改。

## 验收
- 投票/bot 回调、转发、链接、代理切换、删除撤销等任意提示均为居中玻璃小胶囊，不压内容、自动消失；长文本在 420dp 内换行不溢出。
- 本地无 Java 未编译，靠 CI；括号平衡已核。
