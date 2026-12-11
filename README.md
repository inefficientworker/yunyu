# 云屿网盘

Kotlin + Jetpack Compose / Material 3 Expressive 客户端，直接访问深圳职业技术大学超星镜像 API，协议详情见 [PROTOCOL.md](PROTOCOL.md)。

## 为什么选择云屿

因为原版网页压根就没有适配移动端。比例不适配就算了，下载按钮还得把鼠标移动到对应文件那一行才能显示，点半天都不一定能点到。

## 构建与运行

需要 JDK 17 或以上、Android SDK 37.2。支持 Android 7.0（API 24）及以上。

```sh
./gradlew assembleDebug
android run --apks=app/build/outputs/apk/debug/app-debug.apk
```

也可用 Android Studio 打开本仓库根目录。首次打开点击「登录学校云盘」，在官方网页中完成认证。登录成功回到云盘首页时，应用读取页面注入的会话参数并切换为原生文件界面。支持登录页提供的学号、超星账号及其他登录方式，验证码由官方页面处理。

## 功能

- 文件夹层级浏览、分页、类型筛选及排序；目录导航、类型和排序固定在顶栏下方，随顶栏同步变色。
- 使用 ExpandedFullScreenSearchBar 搜索当前目录，沿用类型及排序条件，停止输入 300 毫秒后自动搜索；清空或退出时取消请求，搜索结果与目录列表独立，预览返回保留搜索词和滚动位置。搜索结果操作菜单支持打开所在文件夹，进入时清除类型筛选。
- 所有页面的顶栏固定显示，内容离开顶部后变色，回到顶部后恢复；欢迎、传输、账户、登录及预览页面均接入滚动位置。下拉刷新保留目录列表，刷新及分页使用 Expressive LoadingIndicator。
- 新建文件夹、重命名、移动、置顶、删除到服务器回收站。
- 系统文件选择器上传，系统保存对话框下载；流式读写文件，不整体加载到内存。
- 通过服务端预览链接打开文件，创建有效期 7 天的公开或提取码分享，调用系统分享面板。
- 本次应用会话的传输记录，账号信息，退出并清除本机 Cookie 和网页存储。
- 浅色及深色 Expressive 主题、形变按钮、圆角分组列表和底部操作面板。
- 默认英文、简体中文、繁体中文；跟随系统语言，Android 13 及以上可从系统的应用语言设置独立选择。文件数量与分享有效天数使用复数资源，日期和文件大小采用系统格式。

会话参数保存在应用私有目录，Cookie 由 WebView CookieManager 管理；应用禁用系统备份，不保存账号密码。退出登录清除本机状态。资源 ID 始终使用字符串。

## 验证

```sh
./gradlew assembleDebug assembleDebugAndroidTest lintDebug
adb shell am instrument -w cn.edu.szpu.istudy.pan.android.test/androidx.test.runner.AndroidJUnitRunner
```

## Release 签名与构建

```sh
./gradlew assembleRelease
```

## 法律信息

本项目代码基于 [Apache 2.0](LICENSE) 开源。

本项目与 超星集团 以及 深圳职业技术大学 没有任何关系。API 基于网页分析得出。如侵犯您的权益，请联系删除。

用户使用本项目使用网盘进行的任何操作（包括但不限于：上传、分享文件）均为用户自身行为，与本项目无关。

