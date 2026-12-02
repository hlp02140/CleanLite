## 变更说明
请简要描述本次 PR 解决的问题或新增的功能：

## 关联 Issue
Closes #

## 自测检查
- [ ] `gradle testDebugUnitTest` 全部单元测试通过
- [ ] `gradle assembleRelease` 编译、R8 混淆与 `lintVitalRelease` 通过
- [ ] 若改动了 AIDL 接口，已递增 `versionCode`
- [ ] 删除/卸载等敏感操作具备安全边界校验与二次确认
