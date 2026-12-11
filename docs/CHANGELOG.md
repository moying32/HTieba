# 氢贴吧版本更新日志

按照迭代顺序记录，从 0.1.0 到 0.9.0-rc.3。括号内是 Android 版本码，以 APK 元数据或当时的构建记录为准。日期采用北京时间。有独立验收记录的版本附原文链接。后续新增版本可沿用「改动、验证、来源」的写法。

[0.1–0.4](#0104-原生客户端起步) · [0.5](#05-阅读与交互) · [0.6](#06-输入图库与播放器) · [0.7](#07-聊天稳定性与应用更新) · [0.8](#08-发布流程个人内容与主题)

GitHub 公开预览版有 [0.7.6](https://github.com/moying32/HTieba/releases/tag/v0.7.6)、[0.7.10](https://github.com/moying32/HTieba/releases/tag/v0.7.10)、[0.7.11-dev.3](https://github.com/moying32/HTieba/releases/tag/v0.7.11-dev.3)、[0.8.3](https://github.com/moying32/HTieba/releases/tag/v0.8.3)、[0.8.4](https://github.com/moying32/HTieba/releases/tag/v0.8.4) 和 [0.8.5](https://github.com/moying32/HTieba/releases/tag/v0.8.5)。其他条目来自本地开发、构建或验收记录。

## 0.9.0 候选版

### 0.9.0-rc.3（58，2026-12-11）

- [Issue #5](https://github.com/moying32/HTieba/issues/5)：消息页直接展示回复、@我或点赞，按账号保存所选分类，保留会话入口。
- 支持浏览器通过系统分享打开贴吧帖子或吧链接，也可在应用内搜索框粘贴链接打开。
- 用户主页新增回复、关注的吧和百度返回的吧等级。缺失等级时省略，网络失败可重试。
- 本次公开候选同时包含 0.9.0 开发阶段的新互动图标、吧分区与广播、本机内容过滤及百度云黑名单设置。

## 0.1–0.4 原生客户端起步

### 0.1.0 · 原生阅读初版

- 可读取真实帖子和图片，打开帖子详情和楼中楼，返回时恢复列表位置。
- 增加最近访问、本地收藏和删收藏、浅深色、大正文设置，以及输入贴吧链接打开对应吧。不存在的吧提供提示与重试。
- 官方网页登录白屏改为独立页面打开。2026-11-11 实机验证表单可显示、收藏覆盖安装后保留，完整登录待验。版本码缺少直接记录。[真机记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/device-validation.md#010-历史真机记录)

### 0.2.0（2） · 账号读取、玻璃与分页

- 接入官方网页登录后的账号确认，原生「我的」显示登录态、昵称并可刷新及退出。头像仍有占位问题。
- 悬浮导航和阅读操作栏采用局部玻璃，提供浅深色、跟随系统、增强材质与大字设置。回复草稿可在退出面板和进程重启后恢复。
- 修复吧内后续页因占位字段误报「吧不存在」。2026-11-11 真机通过列表和楼层分页、详情返回位置、断网重试、本地收藏和草稿抽查。[真机记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/device-validation.md#020-历史验收状态)

### 0.3.0（3） · 真实推荐与五项导航

- 接入百度推荐流及逛吧数据，按服务端顺序过滤广告和去重。关注吧读取有实机证据，推荐社区分支待验。
- 改为五项悬浮导航、紧凑信息流和单一设置入口。主题色支持任意六位色值、预览及持久化。增加浏览历史入口，发帖加号先打开官方网页。[开发记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/development-status.md#030-本轮实现) · [真机记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/device-validation.md#030-当前验收状态)

早期档案从版本码 3 跳到 5。版本码 4 对应的版本名、改动和构建状态待补档。

### 0.3.2（5） · 评论、点赞与底栏手势

- 修正身份头像、徽章、吧内等级和图片显示。取消整页淡入和横移，保留底栏透镜横拖与回弹。
- 修复普通评论及主帖点赞的请求与回执判断。指定样本实测普通评论可在两端查看，主帖点赞后可取消。失败或结果不明时保留草稿，楼层和楼中楼点赞未独立实测。[开发记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/development-status.md#032-互动与导航状态下方保留历史记录)

### 0.3.3（6） · 映间主题

- 新增可选的映间 MARGIN 风格，与经典分别保存主题色。浅深色、玻璃、动效和导航收放独立设置。
- 覆盖安装后验证主题切换、进程恢复、浅深色、大字与玻璃横拖。[真机记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/device-validation.md#033-最新验收可选映间主题)

### 0.4.0（7） · 社区能力与自制主题

- 扩展搜索、用户主页、关系、我的帖子和评论、收藏与发布入口。阅读新增只看楼主、跳页及吧资料返回路径。
- 增加多款字体、字号和界面倍率、Claude 风，以及 `.h2theme` 导入、示例导出、教程和删除回退。主题往返导入与设置持久化通过实机抽查，部分云写入仍待验。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-040.md)

## 0.5 阅读与交互

### 0.5.0（8） · 阅读、媒体和搜索

- 收紧帖子排版，突出可点击吧名。恢复短页面过渡，顶部栏可随滚动收放，主要列表和详情支持下拉刷新。
- 大图预览按画质选择独立图片来源，采用原生视频播放与单一全屏入口。加入真实热榜、三类搜索及紧凑搜索历史。字号扩至 50%–150%。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-050.md)

### 0.5.1（9） · 加载反馈、选吧与一键签到

- 完善加载反馈和发帖选吧，加入「管理我的吧」及逐吧签到流程。历史实机对 12 个关注吧签到成功并回读今日已签。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-051.md)

### 0.5.2（10） · 个人页与关系入口

- 重排个人页背景、头像与资料区，调整关注、粉丝等关系入口的胶囊样式。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-052.md)

### 0.5.3（11） · 玻璃滑条与评论方案

- 调整液态玻璃滑条和设置控件，制作评论区设计稿供选择。评论流程的实装随后进入 0.5.4。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-053.md)

### 0.5.4（12） · 评论与图片日常流程

- 实装评论阅读、回复和楼中楼的布局调整，统一操作气泡。完善图片预览、翻页、缩放和工具栏操作。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-054.md)

### 0.5.5（13） · 帖子操作与完整原图

- 评论、点赞、收藏与分享采用等宽等高的胶囊。预览优先完整图片，缺失时从同帖补取，图片预览与列表缓存分开。当轮完成发布构建和匿名原图样本核对，真机待验。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-055.md)

### 0.5.6（14） · 消息定位、分级设置与表情

- 修复点赞身份及回复通知文案。通知和「我的评论」可打开完整原帖并定位楼层或具体子回复。优化正文表情和评论菜单。
- 设置按类别分级，主题、字体与教程可逐级返回。群资料、成员、历史和更早消息有只读样本，官方私信网页在当轮实机持续空白。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-056.md)

### 0.5.7（15） · 图片直接下载

- 图片直接保存到公共下载目录下的 HTieBa 文件夹，保留原始字节和格式。自动命名、避免覆盖，并清理失败残留。Android 16 样本与服务端原图摘要一致。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-057.md)

### 0.5.8（16） · 布局、主题与个人页背景

- 修复图片尺寸越界、深色文字及预览工具栏显隐。界面倍率扩至 50%–150%，个人页底栏常驻，新增账号详情和本地背景替换及恢复。
- 调整主导航过渡、气泡和表情显示，准备搜索及发帖交互稿。实机抽查浅深色、极端倍率、图片和个人页功能。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-058.md)

## 0.6 输入、图库与播放器

### 0.6.0（17） · 分层搜索与发帖

- 搜索采用玻璃输入区、历史卡和热榜分组。发帖将账号选吧、标题正文、附件分开，保留草稿和发布确认。真机通过热榜、吧与用户搜索、草稿恢复，帖子搜索当次超时。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-060.md)

### 0.6.1（18） · 整卡阅读与紧凑操作

- 帖子整卡可打开详情，操作按赞、百度收藏数、评论、本地收藏和转发排列。收紧楼中楼，修订图片双击、双指缩放与工具栏渐显渐隐。实机验证缩放和大字、小界面组合。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-061.md)

### 0.6.2（19） · 收藏数与返回来源

- 收藏数缺失时隐藏占位。打开吧页保存来源，返回原帖、搜索、历史或原栏目。实机抽查多条入口和吧资料弹层的分级返回。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-062.md)

### 0.6.3（20） · 悬浮播放器与长按倍速

- 播放、后退、进度、倍速、静音和全屏合入底部玻璃浮岛，加入自动隐藏及左右长按临时 2 倍速。实机验证播放和长按，尺寸与进度布局根据反馈进入下一轮修订。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-063.md)

### 0.6.4（21） · 紧凑播放器

- 收紧浮岛，调整玻璃效果和进度布局。覆盖倍速恢复、手势取消、多指、切后台、菜单显隐及横竖屏。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-064.md)

### 0.6.5（22） · 图库翻页与播放器重排

- 上下张按钮复用图库手势动画。B 播放器恢复较大的播放圆钮、整宽进度及分层操作，浮岛固定于安全区上方。实机抽查图片首尾、反向、缩放复位及播放器控制。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-065.md)

### 0.6.6（23） · 进度与倍速菜单

- 进度随播放时钟连续绘制，时间贴近轨道，倍速菜单修正宽度和布局倍率。实机抽查播放录屏、拖动、暂停、横竖屏及小界面大字菜单。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-066.md)

## 0.7 聊天、稳定性与应用更新

### 0.7.0（24） · 原生对话界面

- 采用紧凑的 C 聊天布局，收紧会话、搜索、菜单及发送气泡。对接原生私信界面和吧群读取。旧私信通道当时维持关闭，收发待验。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-070.md)

### 0.7.1（25） · 旧私信连接

- 接入旧私信认证和历史同步，改进群消息昵称与头像。实机通过认证及同步请求，返回窗口为空。真实私信及群发消息闭环和旧通道认证传输保护仍待处理。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-071.md)

### 0.7.2（26） · 消息通知入口

- 收紧消息页通知入口的高度和留白，保留点击区域与原有路由。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-072.md)

### 0.7.3（27） · 聊天正确性与验收台账

- 分离历史和刷新状态，补齐失败重试、失效请求隔离、同步时间与阅读锚点。为旧私信增设开关及恢复策略，按功能和写操作建立验收台账。该轮以本地测试为主。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-073.md)

### 0.7.4（28） · 吧群补齐

- 补齐最近群同步、群资料和共享内容索引、群图片连看，接入加入申请和本人撤回的确认流程。真实群写入待验。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-074.md)

### 0.7.5（29） · 群禁言管理

- 新增禁言列表与分页，以及有权限时的禁言、解禁入口，核对成员身份并隔离过期请求。实机读到非空名单，真实禁言和解禁未验。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-075.md) · [实机记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/device-validation-075.md)

### 0.7.6（30） · 发帖选吧

- 新增百度候选搜索、完整关注吧列表、筛选与选中回填。真机验证关注列表及候选回填。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-076.md) · [GitHub 预览版](https://github.com/moying32/HTieba/releases/tag/v0.7.6)

### 0.7.7（31） · B 站反馈整改

- 修订设置返回、减弱动效、楼中楼触底和评论排序，补充楼中楼图片类型解析。加入图片缓存清理、本机隐藏和屏蔽、置顶折叠、画质及装饰徽章开关，点赞成功改由按钮表达。
- 实机仍发现「最新发布」误报吧不存在、热评显示 0 楼、减弱动效切页叠显，随后进入 0.7.8。[整改记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/feedback-fixes-20261121.md) · [实机记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/device-validation-077.md)

### 0.7.8（32） · 三项实机缺陷修复

- 修复吧内「最新发布」误报、热门评论楼层占位及减弱动效页面叠显。限定样本复验非空排序、真实热门列表以及关开减弱动效后的返回表现。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-078.md) · [实机记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/device-validation-078.md)

### 0.7.9（33） · GitHub 应用内更新

- 加入冷启动检查、手动检查、跳过版本、下载和取消、校验与系统确认安装。覆盖安装验证数据及账号保留，检查入口和限流重试有实机记录。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-079.md) · [实机记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/device-validation-079.md)

### 0.7.9+updatefix.1（33） · 限流修复验收包

- 优先读取 GitHub Releases 的公开订阅和附件页面，保留 REST 备用路径及下载校验。沿用版本码 33，以本机测试包验证升级提示、下载、跳过和再次手动检查。[修复记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/update-rate-limit-fix.md)

### 0.7.10（35） · 对外提供限流修复

- 将更稳健的 GitHub 更新来源作为预览版发布，保留按版本跳过、下载完整性与安装校验。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-0710.md) · [GitHub 预览版](https://github.com/moying32/HTieba/releases/tag/v0.7.10)

### 0.7.11-dev（36） · 聊天读取、最简模式和自动完成登录

- 群资料失败可单独重试，消息历史继续读取。补充用户资料备用读取、群历史分页、撤回清理，以及按实际可见消息推进的本机未看状态。
- 增加默认关闭的最简模式，关闭后恢复原偏好。官方临时登录页在确认有效账号后自动返回。聊天弹层返回优先收起键盘。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-0711.md)

### 0.7.11-dev.1（37） · 返回导航修复

- 根据实际导航操作及来源决定退场方向和返回目标。左右边缘手势可跟手及取消，设置子页按明确父页关系返回。[返回导航验收](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/back-navigation-0711.md)

### 0.7.11-dev.2（38） · 中间开发包

- 本地 APK 的内部版本名和版本码已核对。独立改动清单和单独验收结论待补档。相邻迭代集中于返回导航和楼中楼布局。[合并迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-0711.md)

### 0.7.11-dev.3（39） · 楼中楼紧凑排版

- 头像并入作者行，正文使用整宽，作者和操作按可用空间分行。缩小连续回复留白，保留触控区域。
- 真机抽查普通字号、大字号、深色、短列表回弹和连续返回。发布前后源码与原 APK 的留档输入已核对。[楼中楼验收](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/floor-density-0711.md) · [GitHub 预览版](https://github.com/moying32/HTieba/releases/tag/v0.7.11-dev.3)

## 0.8 发布流程、个人内容与主题

### 0.8.0（40） · 图文发布及回复保护

- 图文发帖增加逐图进度、失败恢复和草稿保留。发帖、主帖评论、精确楼中楼回复和云收藏增加提交记录、账号绑定及结果不确定时的核对流程。
- 真机验收图文草稿恢复、回复目标显示及云收藏空列表读取。真实写入与跨端回读仍待验。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-080.md)

### 0.8.0+ui.1（41） · 系统照片选择器与统一输入框

- 发帖和主页背景改用 Android 系统照片选择器，发帖最多九张，主页背景单选。统一发帖、回复、搜索、聊天及资料编辑等输入框。
- 实机通过发帖多选与取消、重启后草稿图片恢复和背景单选入口抽查。旧 Android 的兼容入口待验。来源为本地构建和设备验收记录。

### 0.8.1-dev.1（42） · 浏览历史管理

- 支持逐条勾选、全选、取消全选及批量删除本机浏览历史。我的帖子和评论按各自标识去重，识别重复中间页，分页失败可续试。
- 实机通过批量操作与重启保留。评论定位一条通过，另一条仅打开原帖。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-081-dev1.md)

### 0.8.1-dev.2（43） · 评论定位调查

- 本地开发包用于追查「我的评论」进入原帖后找不到指定回复的问题。留有针对目标、定位参数及页码的探测记录。独立交付说明待补档，定位通过结果见下一版。[合并迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-081-dev1.md)

### 0.8.1-dev.3（44） · 评论定位与历史侧滑复验

- 当建议页码与实际含目标的页不一致时，优先选择含准确评论 ID 的页面。两条评论分别通过普通楼层及楼中楼定位，浏览历史两级侧滑通过。真实跨页及弱网重试待验。[复验记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-081-dev1.md#081-dev3-复验)

### 0.8.2（45） · 个人内容迭代定版

- 将已验收的 0.8.1-dev.3 定版为 0.8.2，递增版本码并重新生成同签名 APK。功能与实机范围沿用 dev.3 记录。[上一开发版验收](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-081-dev1.md#081-dev3-复验)

### 0.8.3（46） · 三项 GitHub Issues 与签到修复

- 签到启动预读、刷新更新状态，点击后优先尝试官方批量签到。推荐页默认四行正文及 75% 缩略图宽度，提供正文行数和图片宽度选项。评论面板可打开官方客户端同一篇原帖，失败时可打开网页，返回保留草稿。
- 同版本签到修复包在官方接口返回 `300000` 后允许「继续未完成」。实机通过逐吧补签 12 个吧及冷启动读回，官方一次批量完成仍待验证。GitHub 提供签到修复包。[迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-083.md) · [GitHub 预览版](https://github.com/moying32/HTieba/releases/tag/v0.8.3)

### 0.8.4（47） · 首轮内置主题

- 首轮增加液态玻璃、毛玻璃、像素、Claude 风和极简五套预设，保留经典和映间入口。实机抽查主题切换、Claude 风设置重启保留与深色大字、像素风开帖及返回。[路线图中的历史验收](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/roadmap-1.0.0.md#下一阶段的两项大任务)

### 0.8.4（48） · 四套主题返工

- 收敛为玻璃、像素、Claude 风和极简。经典与映间迁入玻璃底色，毛玻璃迁入低透明度区间。各主题独立保存浅深色与自定义色。旧独立最简模式移除。
- 后续同码最终构建增强玻璃透明度两端的视觉差异，更新预览底图，复查浅深色和三个透明度档位。[返工与验收记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-084-theme-rework.md)

### 0.8.4（49） · 控件返工与系统返回

- 第二轮调整像素短控件的轮廓和状态，扩展 Claude 风阅读、输入与发布入口样式。玻璃滑杆改用专门的轨道和滑块，常驻阅读和输入控件改用实色，浮层采样未就绪时回退实色。
- 第三轮调整 Android 系统返回键及左右边缘手势的退场过渡，复查推荐页头像、搜索、刷新和互动符号。实机观察到玻璃最高透明度时底栏仍受背景干扰，深色像素搜索页的禁用提交按钮仍保留圆胶囊。
- GitHub 预览版提供同版本码 49 的第三轮 APK。该包留档有 300 项本地测试、发布 Lint 0 错误和 APK 验签记录。[返工与验收记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-084-theme-rework.md) · [GitHub 预览版](https://github.com/moying32/HTieba/releases/tag/v0.8.4)

### 0.8.4（49） · 媒体预览开发包

- 接入 Media3 HLS 与 Telephoto，调整视频拖拽、全屏方向恢复和图片翻页、缩放及下滑退出。单台 Android 16 实测普通视频、横屏返回、多图手势及原图保存。该开发包未替换 GitHub 上的 0.8.4 安装包，其改动随 0.8.5 发布。

### 0.8.5（50） · 图片与表情回复

- 评论支持最多三张图片、快捷 Unicode 表情、草稿恢复和逐图进度。图文发帖与回复共用透明图片和 GIF 上传处理。荣耀 Android 16 实测选图、表情、草稿恢复及回复对象。真实发送和跨端验收待补。[0.8.5 迭代记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/iteration-085.md)

### 0.8.5（51） · 媒体与主题实机修订

- 图片双击缩放改为适屏尺寸的 1.5 倍，修正草稿附件的无障碍描述。播放器更新控件，标准横屏改为单行操作栏；实机验证拖动进度及返回竖屏。
- 像素风重绘底栏和信息流图标，玻璃底栏把未选中标签的图标与文字合入同一块染色层。修复回复图片上传后标识漏读；真机发出并读回 PNG 和 GIF，确认 PNG 透明通道与 GIF 动画，跨端显示仍待验。

### 0.8.5（52） · 玻璃底栏标签渐变

- 未选中标签的染色从中心向外缘渐隐，底栏整体染色减弱。真机验证浅色、深色、大字号及标签切换；305 项单元测试通过。

### 0.8.5（53） · 独立底栏标签渐隐设置

- 外观设置增加渐隐开关、预览和中心透明度滑杆。关闭时保留调节值；手动调整后不随主玻璃透明度变化。未调整过的用户沿用前一版默认外观。
- 真机覆盖安装验证滑杆两端、主玻璃设置互不影响、开关与调节值重启保留，并抽查深色大字号；307 项单元测试通过，发布 Lint 无错误。

### 0.8.6（54） · 搜索、导航与发帖确认

- 调整帖子详情的评论操作、底栏显隐和栏目切换；逛吧区分加载、空列表和刷新失败。
- 搜索支持分类和吧直达，返回时保留输入与结果；搜索和发帖返回时优先收起键盘。
- 发帖增加提交前确认，可核对目标吧、标题和附件顺序，点开附件查看大图，再返回继续编辑。
- 外观支持中英文字体分别设置及本机导入字体，并增加思源宋体、Inter 和 Lora。

已在 Android 16 的前序候选包抽查搜索、发帖确认、草稿恢复和系统返回。0.8.6 签名包已构建，未做新增真机验收；真实发帖、搜索续页、TalkBack 和更多设备仍待验证。

### 0.8.7（55） · 包体优化、分页与图片手势

- 精简三款内置中文字体，保留原有字体选项；缺少的字形由系统字体补齐。安装包从 58.96 MB 降到 24.01 MB，约减少 59%。
- 启动优先加载推荐流，逛吧改为首次进入时加载；推荐、关注、吧内和回复分页按 ID 去重，避免反复加载全重复页。
- 改善历史与收藏对个别损坏记录的兼容，补充网络响应大小限制，并加入本机隐藏帖管理。
- 修复图片首次双指缩放可能误触翻页或下滑关闭的问题；缩回适屏后可继续翻图。

356 项单元测试通过，发布 Lint 无错误。单台 Android 16 已验证从 0.8.6 覆盖升级，以及图片首次双指缩放、平移、翻页和返回。未测量整机性能，也未完成跨设备验收。 [GitHub 预览版](https://github.com/moying32/HTieba/releases/tag/v0.8.7)

## 测试专用构建与许可变更

- **9.5.0（34）更新测试空壳。** 用于测试版本发现、跳过、下载和校验，曾临时创建 Release，测试结束后已移除。产品版本时间线中位于 0.7.9 与 0.7.10 之间。[测试记录](https://github.com/moying32/HTieba/blob/45aa1ec3ceab576b8db865005810cbf74e75a2f6/docs/update-test-950.md)
- **源码授权变更。** 早期版本的 MIT 授权按原范围保留。后续项目自身代码采用 GPL-3.0-only，第三方组件与字体适用各自授权。[许可记录](licensing.md)
