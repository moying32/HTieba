# 氢贴吧 · HTieba

**回到讨论本身。** 用 Kotlin 和 Jetpack Compose 重做贴吧的日常体验，保留吧、楼层和楼中楼，提供紧凑信息流、原生阅读和可调主题。

[在 B 站观看介绍视频](https://www.bilibili.com/video/BV1rjsV6KEex/) · [GitHub Releases](https://github.com/moying32/HTieba/releases) · [版本更新日志](docs/CHANGELOG.md)

## 0.9.4-rc.3 预发行版

版本码 **73**，支持 Android 8.0 及以上。[发行说明](https://github.com/moying32/HTieba/releases/tag/v0.9.4-rc.3) · [下载 APK](https://github.com/moying32/HTieba/releases/download/v0.9.4-rc.3/HTieBa-0.9.4-rc.3.apk)

- 新增吧内搜索，支持按时间或相关度排序、筛选主题帖及定位命中的回复。评论屏蔽词支持关键词与正则，可展开被折叠的楼层。
- 支持收藏帖子图片并在评论编辑器选用，也可按帖子或楼层批量存图。
- 新增全局只读、关注吧置顶和双列布局、定时签到与快捷设置入口。顶部和底栏提供更多自定义选项。
- 修复有真实 1 楼的帖子漏显示投票的问题，保留回复排序、跳页和楼层定位。

402 项单元测试通过，发布 Lint 无错误。单台 Android 16 验证了覆盖安装、投票卡片显示、跳页后回到主帖，以及一次真实单选投票提交与回读。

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
