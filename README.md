# 氢贴吧 · HTieba

**回到讨论本身。** 用 Kotlin 和 Jetpack Compose 重做贴吧的日常体验，保留吧、楼层和楼中楼，提供紧凑信息流、原生阅读和可调主题。

[在 B 站观看介绍视频](https://www.bilibili.com/video/BV1rjsV6KEex/) · [GitHub Releases](https://github.com/moying32/HTieba/releases) · [版本更新日志](docs/CHANGELOG.md)

## 0.9.0-rc.3 预发行版

版本码 **58**，支持 Android 8.0 及以上。[发行说明](https://github.com/moying32/HTieba/releases/tag/v0.9.0-rc.3) · [下载 APK](https://github.com/moying32/HTieba/releases/download/v0.9.0-rc.3/HTieBa-0.9.0-rc.3.apk)

- 消息页直接显示回复、@我或点赞列表，按账号记住上次选择。会话可从消息页顶栏进入。
- 浏览器可通过系统分享打开贴吧链接，应用内搜索框也可粘贴链接跳转。普通网页链接的默认打开方式由 Android 管理。
- 用户主页可切换帖子、回复和关注的吧。回复可定位原帖，吧等级按百度返回的数据展示。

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
