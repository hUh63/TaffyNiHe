## 塔菲逆核 v1.8.60 —— 原子写补全（replace/备份/快照）+ waitgone 接入 expect + 报告表格修复

### 核心 / MCP
- **`taffy_file_replace` 改原子写**：与 `taffy_file_write` 对齐（临时文件 + fsync + rename）。原来 `file.writeText` 会先把目标截断成 0 字节再写，写到一半被杀进程 / 存储写满 = 原文件没了、只剩半截；`.bak` 备份同样改为原子拷贝（新增 `AtomicWrite.copyFrom`，流式写临时文件 + fsync + rename，不整块进内存）。
- **`EditSnapshotService` 的 `meta.json` 改 `AtomicWrite.text`**：半截 meta = 快照存在但不可回滚（orig 还在却「找不到」）。
- **`taffy_file_search` 热路径**：`ignoreCase` 纯文本分支改 `line.contains(query, ignoreCase = true)`，去掉每行 `lowercase()` 的临时字符串分配（大日志/大源码搜索少一堆 GC）。
- **测试**：`AtomicWriteTest` 增加 `copyFrom` 两例（成功无残留临时文件、源不存在返回 false 且不建目标）。

### 虚拟屏
- **`waitgone` 接入脚本断言**：`waitgone` 结果同时回 `found`（= `gone`）——脚本 `expect(want=found/notfound)` 判的是上一步 `found` 布尔，此前对 `waitgone` 恒为 false，`expect want=found` 永远失败。现在可直接断言「文字确实消失了」。
- **脚本报告 Markdown 表格**：`msg` 里的 `\r`/`\n` 压成空格（错误文案带换行会把表格行截断、后面整张表错列）。

