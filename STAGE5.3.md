# Stage 5.3 — 聊天记录缓存秒开 + 三个 UI bug

用户反馈：「下次能不能缓存一下群聊天记录」「每次进入都要转一会」；追加三张截图 bug。

## 现状核查

- TDLib 配置没问题：`useMessageDatabase/useChatInfoDatabase/useFileDatabase = true`，databaseDirectory 持久化，杀进程后本地库在。
- 内存缓存本来就有（HistoryCache 窗口 + 更新同步编辑/删除/新消息），但三处把它废了：
  1. **LRU 只有 3 个窗口**：逛几个群就互相挤掉，重进全量等 TDLib。
  2. **closeChat 后 TDLib 卸载消息**（updateDeleteMessages.from_cache）：旧代码把卸载消息连同更旧的全部截断丢弃——消息明明在内存里，进群却要重新拉。
  3. **onTrimMemory(UI_HIDDEN) 全清**未观察窗口：切后台回来全没了。
- 打开路径：ChatWindow.open 先等 loadFor 完成才 shown，缓存里有也不先渲染；预取只有点击时 150ms，列表可见群不预热。

## 修复

1. 窗口 LRU 3 → 12（每窗上限 300 条不变）；trimmed() 保留最近 6 个未观察窗口。
2. 卸载不再丢消息：窗口标 `stale`（ChatHistory.stale），消息保留。重进先渲染缓存，顶部小玻璃胶囊「更新中…」指示后台刷新；刷新页到达清 stale，失败保留 stale 下次再刷。关闭期间的编辑/删除由刷新纠正，不冒充最新；新消息更新照常入窗。
3. ChatWindow 缓存优先：目标消息/未读分隔/最新页已在窗内则立即 shown + 后台 loadFor 同步（新鲜缓存时 loadFor 本身是 no-op）；不在窗内走原阻塞加载，loading 只在无缓存时出现。
4. 列表预取：RowsShown（可见行含置顶）防抖 300ms 后 prefetchVisible，并发 3，跳过新鲜缓存，stale 的顺带刷新；新一轮替换旧队列，已被对话加入的加载不取消。
5. 失效同步不变：编辑/删除/新消息/投票更新继续实时改窗；stale 窗口的 loadNewest/loadAround 不再跳过，强制回源。

## 三个截图 bug

1. 转发提示条：GlassMaterialSnackbarHost 由整宽 Inverse 深色大黑条改居中液态玻璃小胶囊（Surface tint、onSurface 文字、primary 动作、最大宽 420dp、两侧留白），不遮消息，自动消失不变。
2. 搜索页第一个页签文字看不见：选中指示胶囊画在标签上层且 Half 采样，透镜位移+模糊把选中标签抹掉。指示改 Fallback 只靠 tint（同文件夹 chip 先例），标签锐利可见。
3. 表情面板页签双层形状+白字：调用方 chatGlass（connected 形状）叠在 ToggleButton 包装层自带玻璃胶囊下，画出胶囊内圆形轮廓。去掉调用方玻璃，只留包装层一层胶囊；contentColor/checkedContentColor 显式 onSurfaceVariant/onSurface。

## 验收

- 进过的群/频道/私聊重进秒开无转圈，顶部小胶囊短暂出现后消失；关闭期间的新消息、编辑、删除刷新后正确。
- 列表停留片刻后点任意可见群（含置顶）秒开；快速滑动不卡。
- 切后台回来重进仍秒开；杀进程重进走 TDLib 本地库首屏（onlyLocal 优先）+ 列表预取后秒开。
- 转发提示为居中小胶囊不压气泡；搜索页选中页签文字可见；表情/贴纸/GIF 页签单层胶囊、选中文字可读。

## 风险

- 本地无 Java 未编译，靠 CI；改动为状态字段、条件分支与 modifier，无新 API。ChatHistory 新增带默认值的 stale 字段，旧构造点不受影响。
- 内存：12 窗 × 300 条域对象，数 MB 量级；低内存 trim 保留 6 窗。
- stale 窗口在刷新完成前短暂显示旧编辑状态（有更新中胶囊明示），刷新失败则下次打开再试。
