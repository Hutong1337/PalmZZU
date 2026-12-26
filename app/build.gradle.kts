import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

// ── 签名 ───────────────────────────────────────────────────────────────
// 凭据在仓库根的 keystore.properties（已 gitignore），keystore 文件本身在仓库之外。
// 刻意让 debug 与 release 用**同一套签名**：不同签名不能互相覆盖安装，
// 切换时必须卸载 → 本地数据全丢。
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) keystorePropsFile.inputStream().use { load(it) }
}
val releaseStoreFile = keystoreProps.getProperty("storeFile")?.let { file(it) }
val hasReleaseSigning = releaseStoreFile?.exists() == true
// 原生公式 PoC 默认关闭；本地/CI 对比或验证时用 -PnativeMath=true 开启。
val nativeMathEnabled = (findProperty("nativeMath") as String?)?.toBoolean() ?: false

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.palmzzu.app"
    compileSdk = 36
    // AGP 8.7.3 默认会拉 build-tools 34.0.0（国内下载慢）；本机已装 35.0.0，显式指定避免联网下载
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "com.palmzzu.app"
        minSdk = 31
        targetSdk = 36
        versionCode = 171
        // 版本号不带 -P6 那种阶段后缀（阶段划分是 docs 的事）；预发行用标准 rc 标记（如 1.3.10-rc1），
        // AppUpdate.compareVersions 对它有专门规则：rc < 同号正式版，正式版发布后已装 rc 的用户能看到红点。
        // versionName 递增按特殊进制（次 0-9、修订 10-19），见 docs/process/发版规范.md。
        // ⚠️ 升级判断只认 versionCode（Android 的规则），versionName 是给人看的；
        // 所以改名号（哪怕是"变小"的数字）都不会影响覆盖安装，每次发版 versionCode 必须 +1。
        versionName = "1.2.15"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("boolean", "NATIVE_MATH", nativeMathEnabled.toString())
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("palmzzu") {
                storeFile = releaseStoreFile
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            if (hasReleaseSigning) signingConfig = signingConfigs.getByName("palmzzu")
            // 本地赞助测试包：gradle ... -PsponsorTest=true
            // 打开后 App 视为赞助者，且更新检查直接抓 CNB 清单（跳过 GitHub 探测），
            // 用来验证镜像链路。默认 false；release 恒 false，绝不影响正式包。
            buildConfigField(
                "boolean",
                "FORCE_SPONSOR",
                ((findProperty("sponsorTest") as String?)?.toBoolean() ?: false).toString(),
            )
        }
        release {
            buildConfigField("boolean", "FORCE_SPONSOR", "false")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("palmzzu")
            } else {
                // 缺密钥时禁止回退 debug 签名：否则发出的正式包与老用户签名不一致、无法覆盖安装。
                // 只在真的打 release 包时报错，避免影响 CI 的 debug 单测、lint 与 release 单测。
                val wantsReleaseBuild = gradle.startParameter.taskNames.any { raw ->
                    val name = raw.substringAfterLast(':')
                    val builds = name.startsWith("assemble", ignoreCase = true) ||
                        name.startsWith("bundle", ignoreCase = true) ||
                        name.startsWith("package", ignoreCase = true)
                    builds && name.contains("Release", ignoreCase = true)
                }
                if (wantsReleaseBuild) {
                    throw GradleException(
                        "release 构建缺少签名配置：keystore.properties 或 storeFile 不存在，拒绝回退 debug 签名",
                    )
                }
                logger.lifecycle("⚠️ 未找到 keystore.properties：release 构建将不可用")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            // 纯 JVM 单测里 android.util.Log 等桩方法默认抛 "Stub!"，
            // 会把「测 ViewModel」这条路的每一行 Log.i 都变成异常。
            // 打开后桩方法返回默认值（Log.i 返回 0），ViewModel 单测才能跑。
            isReturnDefaultValues = true
            // 全量单测按核数并行（最多 4 个 JVM），缩短单测墙钟时间；测试内容不变。
            all { it.maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4) }
        }
    }

    lint {
        // 体检瘦身（2026-12-18 用户确认）：关掉两类对本项目无意义又可能耗时的检查
        //  - 依赖库/插件版本更新提醒：要联网查新版本，本项目离线构建用不上
        //  - 多语言翻译完整性：本项目只有中文资源
        disable += setOf(
            "GradleDependency",
            "NewerVersionAvailable",
            "AndroidGradlePluginVersion",
            "MissingTranslation",
            "ExtraTranslation",
            "MissingQuantity",
            "ImpliedQuantity",
        )
    }

    packaging {
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/DEPENDENCIES",
        )
    }

    sourceSets {
        // Room 的 MigrationTestHelper 要从 androidTest 的 assets 里读 schema。
        // KSP 把 schema 导出到 $projectDir/schemas（见文件底部），但不会自动挂成
        // androidTest 的 assets —— 不接这一步，FocusMigrationsTest 会一直报
        // "Cannot find the schema file in the assets folder"（2026-12-03 修）。
        getByName("androidTest").assets.srcDir("$projectDir/schemas")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

// Room 导出 schema，便于日后写迁移。ksp{} 是项目级扩展，必须放在 android{} 之外。
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.coroutines.android)

    // 定时采样电量：学校不提供历史用电量，只能靠自己按点采样差分（每 4 小时一次）
    implementation(libs.androidx.work.runtime.ktx)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // Material You 配色生成（由种子色算出整套 M3 浅/深配色，见 ui/theme/MaterialYouScheme.kt）
    implementation(libs.material.color.utilities)

    // 网络（不用 Retrofit：接口少，且 CAS 登录的 POST 走 query string，裸 OkHttp 更直接）
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    // 校园官网只有 HTML 栏目页；Jsoup 仅用于公开资讯的列表/正文解析，不承载登录会话。
    implementation(libs.jsoup)
    implementation(libs.kotlinx.serialization.json)

    // 本地存储
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.security.crypto)

    // 快递取件：全屏亮码的 Code128 条码 / 二维码生成（纯 JVM，无 Android 依赖）
    implementation("com.google.zxing:core:3.5.3")

    // 原生公式渲染 PoC（-PnativeMath=true 时 MathArticle 走 NativeMathArticle；默认仍用 WebView+KaTeX）
    implementation(libs.jlatexmath.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // ViewModel 单测需要替身：仓库类都是 final class，靠 mockk 的 inline mock 才能替身。
    testImplementation(libs.mockk)

    // 真机自检（androidTest）：像"图书馆会话/记录接口"这类要看设备上的真实登录态与真实
    // 响应的验证，用 instrumentation 比 adb 盲点 UI 可靠得多 —— 依赖直接写死三个，
    // 不进 version catalog（仅此一处用）。
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
