# 氢贴吧 · HTieba

**回到讨论本身。** 用 Kotlin 和 Jetpack Compose 重做贴吧的日常体验，保留吧、楼层和楼中楼，提供紧凑信息流、原生阅读和可调主题。

[在 B 站观看介绍视频](https://www.bilibili.com/video/BV1rjsV6KEex/) · [GitHub Releases](https://github.com/moying32/HTieba/releases) · [版本更新日志](docs/CHANGELOG.md)

## 0.8.7 开发预览版

版本码 **55**，支持 Android 8.0 及以上。[发行说明](https://github.com/moying32/HTieba/releases/tag/v0.8.7) · [下载 APK](https://github.com/moying32/HTieba/releases/download/v0.8.7/HTieBa-0.8.7.apk)

- 精简三款内置中文字体，保留原有字体选项；缺少的字形由系统字体补齐。安装包从 58.96 MB 降到 24.01 MB，约减少 59%。
- 启动优先加载推荐流，逛吧改为首次进入时加载；推荐、关注、吧内和回复分页按 ID 去重，避免反复加载全重复页。
- 改善历史与收藏对个别损坏记录的兼容，补充网络响应大小限制，并加入本机隐藏帖管理。
- 修复图片首次双指缩放可能误触翻页或下滑关闭的问题；缩回适屏后可继续翻图。

356 项单元测试通过，发布 Lint 无错误。单台 Android 16 已验证从 0.8.6 覆盖升级，以及图片首次双指缩放、平移、翻页和返回。未测量整机性能，也未完成跨设备验收。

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

首次运行需下载 Gradle 8.13 和构建依赖。输出位于 `app/build/outputs/apk/release/app-release.apk`。本机生成的测试签名可能与 GitHub APK 不同；覆盖安装需要证书一致。使用和发布规则见[应用内更新](docs/app-updates.md)。

## 制作与授权

本项目由 Codex 和 ChatGPT 协助制作，维护者用于学习与交流。项目代码采用 [GPL-3.0-only](LICENSE)；第三方组件及字体适用其自身授权，见[第三方通知](third-party/README.md)和[许可说明](docs/licensing.md)。
