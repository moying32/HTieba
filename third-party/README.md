# 第三方来源与通知

项目自身代码采用 [GPL-3.0-only](../LICENSE)。第三方组件和资源沿用各自授权。

- 依赖声明见 [Android 构建清单](../app/build.gradle.kts)。随应用分发的通知见 [组件许可证](../app/src/main/assets/third_party_licenses/)和[字体许可证及来源](../app/src/main/assets/font_licenses/)。
- Gradle Wrapper 随附 [LICENSE](gradle/LICENSE) 及 [NOTICE](gradle/NOTICE)；后者也涵盖完整 Gradle 分发包中的组件。
- 六款 OFL 字体附原许可及源文件摘要。两款 Anthropic 字体依维护者既有决定保留，再分发授权未核实。

0.8.7 精简思源宋体、思源黑体和霞鹜文楷的内置字形。原字体与衍生字体摘要及命名记录见 [provenance.json](../app/src/main/assets/font_licenses/provenance.json)，生成方式见 [字体精简脚本](../tools/compact_chinese_fonts.py)。

0.9.4 引入 RE2/J 1.8，用于评论屏蔽词的正则匹配，随包保留[原始许可证](../app/src/main/assets/third_party_licenses/re2j.txt)。
