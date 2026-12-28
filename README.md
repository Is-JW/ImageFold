# 图片还原

Android 和 Windows 图片库，共用带版本标记的 PNG 固定像素置乱格式。任何使用兼容程序的人都能还原图片。此格式不提供保密性。

## Android

Java 原生应用，支持 Android 11 及以上。在 Windows PowerShell 中，准备 JDK 17、Android SDK Platform 35 和 Build Tools 35.0.0。从仓库根目录执行：

```powershell
.\android\build.ps1 -Jdk $env:JAVA_HOME -BuildTools "$env:ANDROID_HOME\build-tools\35.0.0" -AndroidJar "$env:ANDROID_HOME\platforms\android-35\android.jar"
```

输出为 dist/ImageFold-unsigned.apk。使用自己的私有签名密钥签名后即可安装：

```powershell
& "$env:ANDROID_HOME\build-tools\35.0.0\apksigner.bat" sign --ks <密钥库路径> --out dist/ImageFold.apk dist/ImageFold-unsigned.apk
```

将命令中的密钥库占位符替换为实际路径。向已有用户发布覆盖更新需要沿用原来的应用签名。

## Windows

C# 和 WPF，目标为 64 位 Windows，需要 .NET Framework 4.8。在仓库根目录运行 `.\windows\build.ps1`，输出为 dist/ImageFold-Windows.exe。首次启动会在 EXE 同级创建「加密」和「已解密」。收图目录由用户指定。

## 格式与兼容性

Android 算法见 android/app/src/local/imagefold/Codec.java，Windows 实现见 windows/Pixels.cs。当前读取器检查紧随 IHDR 的 tEXt 块，使用 ImageFold 关键字及 shuffle-v1 值。传输工具重新编码 PNG 或移除标记会影响识别和还原。

## 0.6 局部蒙版

选择「局部蒙版」，在图片上拖动框选，可撤销、清空。保存后到「加密」图库关闭「解密预览」查看分享效果，开启则一次还原所有框。「保存到已解密」导出还原图。传输时请发送 PNG 文件，避免压缩、截图或去除附加块。旧版不支持局部蒙版。全图加密和旧图还原继续可用。

局部 PNG 在 IHDR 后写入 ifMK 私有块。数据为大端 32 位版本号 1，后接 1 至 32 组 x、y、宽、高，单位为原图像素。每框至少 2×2，总面积上限为图片面积的四倍。按框选顺序以种子 1729 独立打乱每框内按行排列的像素，重叠部分逆序还原。无口令保护。Android 位图对半透明像素的预乘处理可能影响颜色精度。
