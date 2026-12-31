# 氢贴吧 · HTieba

**回到讨论本身。** 用 Kotlin 和 Jetpack Compose 重做贴吧的日常体验，保留吧、楼层和楼中楼，提供紧凑信息流、原生阅读和可调主题。

[在 B 站观看介绍视频](https://www.bilibili.com/video/BV1rjsV6KEex/) · [GitHub Releases](https://github.com/moying32/HTieba/releases) · [版本更新日志](docs/CHANGELOG.md)

## 1.1.0 正式版

版本码 **78**，支持 Android 8.0 及以上。安装包沿用 1.0.0 的签名证书。[发行说明](https://github.com/moying32/HTieba/releases/tag/v1.1.0) · [下载 APK](https://github.com/moying32/HTieba/releases/download/v1.1.0/HTieBa-1.1.0.apk)

- 在「设置 → 交互与动效」中可将动效速度调至 0.1× 至 2×，默认 1×。开启减弱动效后，速度设置会保留到恢复动效时生效。
- 调整底栏切换、返回手势和媒体预览的过渡动画。设置备份可保存动效速度。
- 恢复三段式版本号。已安装 1.1 的用户请下载 APK 覆盖安装，无需卸载。

## 主要功能

- 浏览推荐、关注及吧页面，按分类搜索；支持原生帖子详情、楼层和楼中楼。
- 阅读和预览图片、动图、视频；评论可带图片和表情，编辑时保留草稿。
- 支持本地收藏、浏览历史、管理我的吧及一键签到。部分云端互动和消息功能仍在验证。
- 内置玻璃、像素、Claude 风和极简主题，支持浅深色、字体、字号和材质设置。

## 构建与运行

需要 **JDK 21**、Android SDK Platform 36 与 Build Tools 35.0.0。设置 `JAVA_HOME` 和 `ANDROID_HOME` 后，在 Windows PowerShell 运行：

```powershell
.\gradlew.bat :app:assembleRelease
```

首次运行需下载 Gradle 8.13 和构建依赖。输出位于 `app/build/outputs/apk/release/app-release.apk`。默认构建输出未签名。用 `-PhtiebaPreviewSigning=true` 生成本机预览签名包；覆盖安装要求证书一致。见[应用内更新与签名](docs/app-updates.md)和[隐私与数据存储](docs/privacy.md)。

## 制作与授权

本项目由 Codex 和 ChatGPT 协助制作，维护者用于学习与交流。项目代码采用 [GPL-3.0-only](LICENSE)；第三方组件及字体适用其自身授权，见[第三方通知](third-party/README.md)和[许可说明](docs/licensing.md)。
