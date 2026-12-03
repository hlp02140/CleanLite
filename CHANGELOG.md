# Changelog

All notable changes to **CleanLite（全盘清）** will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [2.3.0] - 2026-12-03

### Added
- **智能目录排序与哈希分桶折叠（`DirectoryGrouper`）**：自动将 QQ `chatpic/chatraw/<hex>`、微信 `image2/<hex>/<hex>` 与 `textstatus/v2_<hash>` 等高基数哈希碎片子目录折叠为逻辑目录，并严格按照「最新修改 / 最早修改 / 体积最大 / 体积最小」重排目录顺序；文件列表与应用详情排序栏首位新增一键「按目录分组 / 全局平铺」切换。
- **全盘深度扩展覆盖**：Shizuku 穿透范围扩展至 `Android/media`；`MagicSniffer` 阈值下调至 512 B 并改为嗅探全盘所有未识别后缀（同时跳过日志/数据库/原生库以提速）；`FileClassifier` 支持剥离 `.jpg_`/`.png_` 尾下划线及 `.1`/`.tmp`/`.bak` 改名后缀并新增 B站 `.blv` 等格式。
- **更多主流软件共享目录归属与聊天媒体识别**：补全 QQ（`/thumb/`、`/qq_favorite/`、`/qq_collection/`、`/flash_transfer/`、`/tencent/audio/`、`Movies/QQ`）、微信（`/textstatus/`、`/web_preload_image/`、`/remark/`、`/openapi_cache/`、`Movies/WeiXin`）、抖音（`DCIM/douyin`）、剪映（`DCIM/JianYing`）、拼多多（`DCIM/Pindd`）与 UC（`Download/UCDownloads`）归属映射。

### Changed
- **扫描性能优化**：全盘与 Shizuku 扫描仅对目录执行 `Os.lstat` 软链接循环检测，避免对数万个普通文件做冗余系统调用，显著缩短扫描耗时。

### Fixed
- **修复按「最新修改」排序时旧大目录顶置掩盖今日聊天文件的问题**。
- **修复空间分析页「超大文件 Top 20」标签折行与清理诊断行文字紧贴按钮的问题**。

## [2.2.1] - 2026-12-03

### Fixed
- **修复国产系统限制「读取应用列表」导致已装应用全部误判为「已卸载残留」的问题**：新增 `InstalledAppResolver` 四层解析机制，在 vivo OriginOS / HyperOS / ColorOS 等拦截 `getInstalledApplications()` 时自动通过 Shizuku `pm list packages -s / -3 --user 0` 完整恢复主空间用户应用与系统应用清单；无 Shizuku 时自动回退桌面查询 + 单包探测，在完全受限场景下保守处理避免误标残留并新增「去授权」引导。
- **修复应用分身列表误混入残留目录问题**：Shizuku 分身包枚举严格以 `pm list packages` 为准，不再把 `Android/data` 目录名直接视为已装分身，精确区分已装分身、系统组件与真正残留。
- **修复应用列表与文件列表标签排版挤压**：为长包名/长应用名卡片增加弹性省略约束与单行徽章保护，修复「已卸载残留」标签竖排错位及详情页 `v已卸载残留` 文案问题，并将文件行标签升级为自适应 `FlowRow`。

## [2.2.0] - 2026-12-02

### Added
- **应用分身独立全量扫描**：通过 Shizuku 自动发现系统分身空间（如 vivo/iQOO、MIUI、ColorOS 的 `999` 分身用户 `/storage/emulated/999`），全量扫描分身目录并在「全盘应用专项」中生成独立分身应用条目与专属「应用分身」筛选，支持按 `userId` 独立清理缓存与安全卸载分身而不影响主应用。
- **后台持续扫描/查重 + 状态栏实时进度通知**：新增 `ScanForegroundService` 前台进度通知服务，全盘扫描与重复文件检测支持退回首页或切至后台继续运行，状态栏实时展示进度条并在完成后发送通知提醒。
- **聊天记录文件专项识别与筛选**：增强对 QQ（`chatpic`/`shortvideo`/`ptt`/`QQfile_recv`/`diskcache`）、微信（`MicroMsg` 各媒体/语音/下载目录及 `.apk.1` 改名安装包）、抖音（IM 聊天缓存与下载目录）的识别，新增 `SILK`/`AMR` 语音魔数识别并在应用详情页提供一键「聊天记录文件」筛选。
- **完整年月日日期与快捷排序栏**：全应用文件列表统一显示 `yyyy-MM-dd HH:mm` 完整修改年月日，并新增一键按「体积最大 / 最新修改 / 最早修改 / 体积最小」自由排序。

### Fixed
- **修复重复文件查重退出界面再进入时重置进度的问题**：退出查重页不再取消后台查重任务，再次进入同一查重范围无缝衔接实时进度。

## [2.1.0] - 2026-12-02

### Added
- **手机存储空间智能分析页**：基于 Jetpack Compose `Canvas` 绘制环形占比图与多段存储结构条，提供清理潜力诊断（建议安全清理 / 重复文件冗余 / 已卸载残留 / 高风险核心数据保护区）以及「应用 Top 10 / 目录 Top 10 / 超大单文件 Top 20」排行。
- **单应用内专项查重与清理**：在 QQ、Telegram、微信等单个应用详情页内直接启动该应用专属的重复图片、重复视频、重复文档检测与一键清理。
- **建议安全清理文件快捷视图**：从空间分析页一键查看并批量清理全盘可安全清理的缓存与安装包。

### Changed
- **全盘应用列表重构**：将「用户应用」与「系统应用」彻底分离为互斥筛选（`有产生文件` / `用户应用` / `系统应用` / `已卸载残留`），每个标签均显示实时计数；修正更新过的预装系统应用归类逻辑。

### Fixed
- **修复多机型跳转文件管理器失败问题**：补充 ColorOS / Oplus / OnePlus / 荣耀 / vivo / 小米 / 三星及 MT 管理器、Material Files、FV 等近 30 种常见文件管理器包名，并加入桌面应用动态关键词发现与 `ACTION_OPEN_DOCUMENT_TREE` 兜底策略。

## [2.0.0] - 2026-12-02

### Added
- **重复文件一键清理**：三阶段精确查重（体积初筛 → 首尾 16KB 特征 → 全量 SHA-256），Shizuku 私有目录在特权进程内就地计算哈希；智能保留最优副本并支持一键清理冗余副本。
- **全盘应用扫描与专项清理**：关联全盘文件与已安装/已卸载应用，支持按应用查看其产生的各类文件、清理缓存、跳转系统存储设置以及「清空外部数据缓存 + 彻底卸载」。
- **文件清理建议与三档风险提示**：基于规则引擎标注 `建议清理` / `按需确认` / `高风险慎删` 与所属软件，批量删除高风险文件时二次确认弹窗额外高亮预警。
- **文件夹跳转系统文件管理**：在目录卡片、分组头、重复列表与预览弹窗支持跳转系统文件管理。

## [1.0.0] - 2026-12-02

### Added
- 初始版本发布：全盘直扫（无视 `.nomedia` 与隐藏目录）、Shizuku 穿透扫描 `Android/data` 与 `Android/obb`（`ParcelFileDescriptor` 流式传输）、文件头魔数嗅探无后缀媒体、7 大文件分类、目录与软件归属映射、图片/视频/APK 缩略图与详情预览、二次确认永久批量删除。
