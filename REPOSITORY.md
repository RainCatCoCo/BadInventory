# 仓库说明

本文件说明 Bad Inventory 公开仓库的目录组织、源码位置、版本产物和发布规则。模组的功能、安装、基本操作与功能更新摘要见 [README.md](README.md)。

## 快速索引

| 想找什么 | 去哪里 |
|---|---|
| 安装模组 | [Releases](https://github.com/RainCatCoCo/BadInventory/releases) 中对应加载器的**成品 jar** |
| 模组源码 | `common/src/`、`fabric/src/`、`neoforge/src/`、`buildSrc/src/`；历史版本源码可检出对应 `v<版本>` tag |
| 已打包的源码包 | `libs/<loader>/<libs-version>/<version>/source/*-sources.jar`（不是 Release 附件，不能安装进 `mods/`） |
| 公共 API 文档 | [docs/api/README.md](docs/api/README.md)，按版本在 `docs/api/<version>/` |
| 构建脚本 | `build.gradle`、`settings.gradle`、`gradle.properties`、`gradle/`、`gradlew`、`gradlew.bat`、`buildSrc/` |
| 许可证 | [LICENSE](LICENSE)（MIT） |

## Release 与源码

- **GitHub Release 只发布成品文件（可安装的成品 jar），不再把源码包作为 Release 附件发布。**
- 源码不单独发布为 Release 文件，而是保存在仓库中：
  - 当前可读的源码目录：`common/src/main/java`、`common/src/main/resources`、`fabric/src/`、`neoforge/src/`、`buildSrc/src/`、根目录构建脚本。
  - 每个已发布版本都有对应 tag（例如 `v0.1.0beta`、`v0.1.1beta`、`v0.1.2beta`）；用 `git checkout v0.1.2beta` 或 GitHub 的 tag 页面可查看该版本的完整源码。
  - 每个版本的源码包仍保留在仓库的 `libs/` 中：`libs/<loader>/<libs-version>/<version>/source/*-sources.jar`。这是源码归档，不是可加载的模组。
- `dev` 版本不上传、不发布；公开仓库只保留经确认发布的非 dev 版本和对应源码。

## 目录结构

| 路径 | 内容 |
|---|---|
| `common/src/main/java/` | 共享模组逻辑与公共 API；公共 API 包位于 `dev.raincatcoco.badinventory.api` 与 `dev.raincatcoco.badinventory.api.radial` |
| `common/src/main/resources/` | 共享资源、语言文件与 mixin 配置 |
| `fabric/src/` | Fabric 入口、客户端入口及 Fabric 侧资源 |
| `neoforge/src/` | NeoForge 入口、客户端入口以及精妙背包 / AE2 / Curios 等 NeoForge 侧集成 |
| `buildSrc/src/` | Gradle 构建逻辑 |
| `gradle/`、`gradlew`、`gradlew.bat` | Gradle Wrapper |
| `build.gradle`、`settings.gradle`、`gradle.properties` | 多模块构建配置、依赖与版本号 |
| `libs/` | 版本产物归档；目录布局见下文 |
| `docs/api/` | 公共 API 文档及按版本保存的只读快照 |
| `logs/README.md`、`tools/collect-log.ps1` | 本地开发运行日志的归档约定与辅助脚本 |
| `README.md`、`REPOSITORY.md`、`LICENSE` | 使用说明、仓库说明、许可证 |

## 版本产物：`libs/`

每个版本位于 `<loader>/<libs-version>/<version>/`：

```text
libs/
  common/1.21.1/<version>/
    badinventory-common-1.21.1-<version>.jar
    source/badinventory-common-1.21.1-<version>-sources.jar
  fabric/0.20.1/<version>/
    badinventory-fabric-1.21.1-<version>.jar
    source/badinventory-fabric-1.21.1-<version>-sources.jar
  neoforge/21.1.248-21.1.268/<version>/
    badinventory-neoforge-1.21.1-<version>.jar
    source/badinventory-neoforge-1.21.1-<version>-sources.jar
```

- 版本目录根下是成品 jar；`source/` 子目录下是 `-sources.jar` 源码包。两者分开存放。
- **可安装的 Release 成品**是 `fabric/...` 与 `neoforge/...` 版本目录根下的 jar。`common` 的 jar 是内部共享产物，不能单独安装；`-sources.jar` 只是源码包，也不能安装。
- `neoforge` 的 `<libs-version>` 是归档目录标签 `21.1.248-21.1.268`（对应支持的 NeoForge 范围），构建基线仍是 `neoforge_version=21.1.268`（见 `gradle.properties`）。
- 从 `0.1.0beta` 起，非 dev 版本及其产物保留在仓库中：目前 `libs/` 包含 `0.1.0beta`、`0.1.1beta`、`0.1.2beta` 三个发布版本。
- 本地构建 `gradle build` 直接写入 `libs/` 的当前版本目录；开发中版本不进入公开仓库。

## API 文档

- 索引入口：[docs/api/README.md](docs/api/README.md)
- 当前已发布的版本目录：`docs/api/0.1.0beta/`、`docs/api/0.1.1beta/`、`docs/api/0.1.2beta/`
- 每个版本目录包含 `inventory-merge.md` 与 `radial.md`，发布后作为只读快照保留；API 变化时新增版本目录，不覆盖旧快照。
- `docs/` 下仅公开 API 文档；设计记录、验证日志等内部开发文档不在公开仓库中。

## 从源码构建

需要 JDK 21。仓库使用 Gradle Wrapper：

```bash
./gradlew build
```

构建需要工作区共享环境中的第三方开发依赖（不随仓库分发）；具体前提与目录约定见 [README.md](README.md) 的“从源码构建”一节。本地开发中版本不会作为 GitHub Release 发布。

## 问题反馈与许可证

- Bug 反馈与功能建议请使用仓库的 [Issues](https://github.com/RainCatCoCo/BadInventory/issues)。
- 本项目采用 [MIT License](LICENSE)。
