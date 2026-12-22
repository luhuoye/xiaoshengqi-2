# 番茄图片混淆 (Tomato Image Obfuscator)

基于 **Gilbert 广义希尔伯特曲线 + 黄金比例偏移** 的 Android 图片混淆 / 解混淆工具。

算法与网络上流行的「小番茄图片混淆」网页版一致，支持：

- 选择文件夹批量导入
- 多选图片
- 混淆 / 解混淆（可逆）
- 自定义密钥系数
- 保存到相册（PNG 无损）
- 完全离线，图片不上传

## 原理

```
φ ≈ 0.6180339887
offset = round(φ × width × height × key)  mod  (width × height)

混淆：   dst[curve[(i + offset) % N]] = src[curve[i]]
解混淆： dst[curve[i]]                = src[curve[(i + offset) % N]]
```

`curve` 是覆盖整个矩形的 Gilbert 空间填充曲线，保证每个像素恰好访问一次。

> **注意**：这是像素位置置乱，不是密码学加密。任何人用相同工具都能还原。

## 功能界面

1. **选择文件夹** —— 一键导入整个目录的图片
2. **添加图片（可选多张）** —— 从相册多选
3. **密钥系数** —— 默认 1.0（标准小番茄），可调整偏移
4. **混淆 / 解混淆 / 保存 / 清空**

## 用 GitHub Actions 编译 APK

1. 把本仓库推到你的 GitHub
2. 打开 **Actions** 页面
3. 选择 **Build APK** → **Run workflow**
4. 等待完成后，在 Artifacts 下载 `TomatoImageObfuscator-debug.apk`

也可以直接在本地：

```bash
./gradlew assembleDebug
# APK 位置：app/build/outputs/apk/debug/app-debug.apk
```

## 兼容性

- Android 7.0 (API 24) 及以上
- 建议使用 PNG 保存以保证可逆；JPEG 会因有损压缩导致无法完美还原

## 参考

- Gilbert 曲线：https://github.com/jakubcerveny/gilbert
- 小番茄算法公开实现（网页 / Python / C++ 等）

## License

MIT
