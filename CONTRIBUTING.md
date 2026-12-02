# 参与贡献（Contributing）

感谢关注 **CleanLite（全盘清）**！欢迎通过 Issue 或 Pull Request 一起完善这个轻量化工具。

## 开发原则

- **保持轻量与离线**：避免引入重量级框架、广告 SDK 或非必要网络权限，严格控制 Release 包体积与内存占用。
- **数据安全优先**：涉及删除、卸载与 Shizuku 特权操作时必须做好路径/包名边界校验与二次确认，禁止隐式删除用户原片或数据库。
- **逻辑与测试同步**：核心扫描、分类、哈希与规则引擎代码请保持纯 Kotlin/JVM 可测性，并在 `app/src/test` 补充对应的 JUnit 单元测试。

## 提交规范（Conventional Commits）

建议使用统一的提交信息前缀：

- `feat:` 新功能（如 `feat: add app-scoped duplicate finder`）
- `fix:` Bug 修复（如 `fix: support ColorOS file manager discovery`）
- `perf:` 性能优化
- `refactor:` 代码重构
- `docs:` 文档更新
- `test:` 补充或修正测试
- `chore:` 构建配置与 CI 维护

## Pull Request 检查清单

1. 本地已通过 `gradle testDebugUnitTest` 全部单元测试。
2. 本地已通过 `gradle assembleRelease`（确保 R8 混淆与 `lintVitalRelease` 无报错，且 Shizuku AIDL / `StorageUserService` 规则未被裁剪）。
3. 如修改了 `IStorageUserService.aidl`，请同步递增 `app/build.gradle.kts` 中的 `versionCode`。
