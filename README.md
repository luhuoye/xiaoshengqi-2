# 淆生器A 1.0.1

原版 APK 内置安装启动版。`app/src/main/assets/original.apk` 为上传的原版 APK，未修改、未重签名。应用包名 `com.xiaoshengqi.A`，原版包名 `io.github.fqt`。安装原版需 Android 系统确认，可能需允许此来源安装。安装后通过按钮打开原版；原版是独立应用，不是在本应用进程内运行。原版的权限、签名、架构及功能限制仍然适用。

此方案不提供原版内部算法的调用接口，也不实现十路原版并行或将原版界面嵌入本应用。`legacy/` 保存上一版实验性源码，不参与编译；其 JNI 接口未验证，不应视为兼容实现。原版 APK 的再分发请确认具有相应授权。

GitHub：将本目录全部文件（含隐藏的 .github）上传仓库，Actions → Build APK → Run workflow，下载 artifact。未在本环境实际编译或真机验证。原版 APK 仅包含 arm64-v8a 原生库，需兼容设备。请先备份图片。
