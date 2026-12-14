# AGENTS.md

## 测试与真机操作约束

- **未经用户明确授权，禁止在真机上运行 `connectedDebugAndroidTest`**（包括任何会安装、卸载或覆盖真机已安装应用的仪表测试命令）。
- 默认本地验证可运行 `./gradlew testDebugUnitTest compileDebugAndroidTestKotlin lintDebug` 或 `./gradlew assembleDebug assembleDebugAndroidTest`。
