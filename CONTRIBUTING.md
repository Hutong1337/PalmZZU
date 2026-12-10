# 参与开发

这是一个单人长期维护的小项目（用户规模几十人），所以协作方式刻意做得很轻：
**Issue 只有一个入口，发版只有一个人做，代码边界靠脚本守。**

## 环境

| 项 | 值 |
| --- | --- |
| JDK | 17（`gradle.properties` 里有说明；不要用 Android Studio 自带的 JBR 25 同步） |
| Gradle | 8.10（仓库自带 wrapper） |
| Android SDK | compileSdk 36 / minSdk 31 / targetSdk 36 |
| 依赖 | 全部可离线；`GRADLE_USER_HOME` 指向本地缓存目录即可 `--offline` 构建 |

```bash
./gradlew :app:assembleDebug          # 构建
./gradlew :app:testDebugUnitTest      # 单测（唯一必须全绿的检查）
bash tools/check-architecture.sh      # 分层依赖护栏
```

## 代码边界（会被脚本拦）

单向依赖：`core → domain → data → ui`。

- `domain` **不许** import `data` / `ui`；业务口径（预算、分类、节次）都放这里，且要能纯 JVM 测试。
- `ui` **不许** import `data` 的内部实现包（`data.db`/`data.repo`/`data.update`…），
  一律经 `AppGraph` 或 `domain` 模型取数。构造函数注入 `*Repository` / `*PrefsStore` 是唯一例外。
- `core` 不依赖任何业务层。

`tools/check-architecture.sh` 是 CI 的第一道门，**提交前自己跑一次**。

## 提交与测试

- 金额一律存**分**（`Long`）；日期用 `LocalDate`；不要把格式化逻辑塞进 `domain`。
- 新增纯逻辑先写测试（`app/src/test`），再改 UI。UI 测试不是硬性要求，但核心状态机（日期、
  版本比较、预算判定、下载校验）必须有单测。
- 提交信息用中文动词开头，一条提交只做一件事（`修复…`、`新增…`、`重构…`）。
- **日常提交不动版本号**，`versionCode` 只在发版 commit 里 +1（见 `docs/process/发版规范.md`）。

## 发版

只有维护者执行，且默认**不发版**。流程见 `docs/process/发版规范.md`：
一次 `./scripts/release.sh <version>` 会构建、打 tag、建 GitHub Release 并上传 APK。

## Issue 与 PR

- Issue / PR 统一在 [GitHub](https://github.com/Hutong1337/PalmZZU) 提（唯一入口）。
- PR 请小而聚焦：一个 PR 只解决一件事，附上"为什么这么改"和验证方式。
- 涉及用户数据的改动（数据库 schema、迁移、备份规则）请额外说明升级路径与回滚方式。

## 不要做的事

- 不要把 APK 提交进 git（二进制会永久留在历史里，仓库会膨胀到无法 clone）。
- 不要引入统计 SDK、广告 SDK、或任何会把用户数据发出去的依赖。
- 不要为「兼容旧版」保留无用分支：用户就几十个，升级是可控的，代码简单比向后兼容重要。
