import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// 内核产物来源（两选一，自动判定）：
//   1. 本地开发：frp-source/out/<版本>/arm64-v8a/ 已编译好 → 直接作为 jniLibs 源
//   2. CI / 干净克隆：没有 out/ → 解包仓库里的 frp-source/vendor/<版本>/arm64-v8a.zip
// vendor 由 frp-source/bridge/package-vendor.ps1 生成（build.ps1 编译后自动调用），
// 这样 CI 不需要 NDK、Go 与 frp 源码，构建结果可控可复现。
// 多内核并存：每个版本输出独立文件名（libfrpc_core_v72.so / libfrpc_core_v53.so ...），
// 因此可以同时打进一个 APK，由用户在每台服务器上选择用哪个内核。
val frpVersions: List<String> = providers.gradleProperty("frpVersions")
    .getOrElse("v0.72.0,v0.53.2")
    .split(',')
    .map { it.trim() }
    .filter { it.isNotEmpty() }

val abiName = "arm64-v8a"
val vendorRoot = rootProject.file("frp-source/vendor")
val nativeStaging = layout.buildDirectory.dir("frp-native").get().asFile

data class KernelArtifacts(
    val version: String,
    val tag: String,
    val abi: String,
    val outDir: File,
    val zipFile: File,
    val core: String,
    val jni: String,
)

fun kernelTag(version: String): String {
    val m = Regex("""^v?(\d+)\.(\d+)""").find(version) ?: error("无法从版本号推导标签: $version")
    val major = m.groupValues[1].toInt()
    val minor = m.groupValues[2].toInt()
    return if (major == 0) "v$minor" else "v$major$minor"
}

val kernels: List<KernelArtifacts> = frpVersions.map { v ->
    val tag = kernelTag(v)
    val out = rootProject.file("frp-source/out/$v")
    KernelArtifacts(
        version = v,
        tag = tag,
        abi = abiName,
        outDir = out,
        zipFile = File(vendorRoot, "$v/$abiName.zip"),
        core = "libfrpc_core_$tag.so",
        jni = "libfrp_jni_$tag.so",
    )
}

// 本地已编译好（out/ 下每个内核的 .so 都在）则走开发模式，否则解包 vendor
val localOutReady: Boolean = kernels.all { k ->
    File(File(k.outDir, k.abi), k.core).isFile && File(File(k.outDir, k.abi), k.jni).isFile
}

val vendorReady: Boolean = kernels.all { it.zipFile.isFile }

// jniLibs 源目录：每个内核一个目录，其下为 <abi>/*.so
val nativeSrcDirs: List<File> =
    if (localOutReady) kernels.map { it.outDir }
    else kernels.map { File(nativeStaging, it.version) }

android {
    namespace = "com.w2018.frpmate"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.w2018.frpmate"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "1.0.3"

        // 仅支持 arm64-v8a（与 frp 内核编译目标一致）
        ndk { abiFilters += "arm64-v8a" }
    }

    // 统一签名：debug / release / CI 共用同一套 keystore，禁止混用不同证书
    // （混用会导致覆盖安装失败 INSTALL_FAILED_UPDATE_INCOMPATIBLE）。
    // keystore 只放本机 / CI secret（绝不入库），口令经环境变量或 local.properties 传入：
    // 取值优先级：环境变量（CI secrets）> local.properties（本地，已 gitignore）> 默认路径。
    val localProps = Properties().apply {
        val f = rootProject.file("local.properties")
        if (f.isFile) f.inputStream().use { load(it) }
    }
    fun signValue(envKey: String, propKey: String, def: String? = null): String? =
        System.getenv(envKey)?.takeIf { it.isNotBlank() }
            ?: localProps.getProperty(propKey)?.takeIf { it.isNotBlank() }
            ?: def

    val sharedStoreFile = File(
        signValue(
            "RELEASE_STORE_FILE",
            "release.storeFile",
            rootProject.file("frpmate-release.jks").absolutePath
        )!!
    )
    val sharedStorePass = signValue("RELEASE_STORE_PASSWORD", "release.storePassword")
    val sharedKeyAlias = signValue("RELEASE_KEY_ALIAS", "release.keyAlias", "frpmate")
    val sharedKeyPass = signValue("RELEASE_KEY_PASSWORD", "release.keyPassword") ?: sharedStorePass

    check(sharedStoreFile.isFile && !sharedStorePass.isNullOrBlank()) {
        "缺少签名材料：" + sharedStoreFile.absolutePath + "\n" +
            "本地：把 keystore 放到该路径，或在 local.properties 写入 " +
            "release.storePassword / release.keyAlias / release.keyPassword\n" +
            "CI：从 secrets 还原 keystore，并设置 RELEASE_STORE_FILE / RELEASE_STORE_PASSWORD / " +
            "RELEASE_KEY_ALIAS / RELEASE_KEY_PASSWORD"
    }

    signingConfigs {
        create("shared") {
            storeFile = sharedStoreFile
            storePassword = sharedStorePass
            keyAlias = sharedKeyAlias
            keyPassword = sharedKeyPass
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = true
            applicationIdSuffix = ""
            // 与 release 同一证书：两台设备可以互相覆盖安装，CI 产物也能直接覆盖本地调试包
            signingConfig = signingConfigs.getByName("shared")
        }
        release {
            // R8 混淆 + 资源压缩；规则见 proguard-rules.pro（保 JNI / Compose / OkHttp 反射点）
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("shared")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildFeatures {
        compose = true
        buildConfig = true
        // 第二个内核跑在独立进程（:kernel_alt），主进程通过 AIDL/Binder 调用它
        aidl = true
    }

    // 每个内核一个源目录；jniLibs 要求「<abi>/xxx.so」布局
    sourceSets["main"].jniLibs.srcDirs(nativeSrcDirs)

    packaging {
        jniLibs {
            // false: .so 不压缩、安装时直接映射（加载更快，APK 更大）
            useLegacyPackaging = false
            keepDebugSymbols += "**/*.so"
        }
    }

    lint { abortOnError = false }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
}

// vendor 模式：把 vendor/<版本>/<abi>.zip 解包到 build/frp-native/<版本>/<abi>/
// （inputs/outputs 声明后 Gradle 会自行判断是否需要重跑）
val unpackFrpNative by tasks.registering {
    onlyIf { !localOutReady }
    kernels.forEach { k -> inputs.file(k.zipFile) }
    outputs.dir(nativeStaging)
    doLast {
        nativeStaging.mkdirs()
        kernels.forEach { k ->
            val dest = File(nativeStaging, "${k.version}/${k.abi}")
            dest.deleteRecursively()
            dest.mkdirs()
            copy {
                // 只取 .so：头文件与 manifest 不需要参与打包，混进 abi 目录会污染 jniLibs
                from(zipTree(k.zipFile)) { include("**/*.so") }
                into(dest)
            }
            logger.lifecycle("[frp] 解包 ${k.zipFile.name} -> ${dest.relativeTo(project.rootDir)}")
        }
    }
}

// 构建前校验内核产物存在，缺失时给出可执行的修复提示而不是难懂的链接错误
val checkFrpLibs by tasks.registering {
    doLast {
        if (!localOutReady && !vendorReady) {
            throw GradleException(
                "缺少 frp 内核产物：既没有 frp-source/out/ 下的 .so，也没有 vendor 压缩包。\n" +
                    "请执行: cd frp-source/bridge; ./build.ps1 -FrpVersion " +
                    kernels.joinToString(",") { it.version } +
                    "\n（该命令会编译 .so 并自动刷新 frp-source/vendor/*.zip）"
            )
        }
        if (localOutReady) {
            logger.lifecycle("[frp] 内核来源: frp-source/out（本地已编译）")
            kernels.forEach { k ->
                listOf(k.core, k.jni).forEach { name ->
                    val f = File(File(k.outDir, k.abi), name)
                    logger.lifecycle("[frp] ${k.version} $name: ${f.length() / 1024 / 1024} MB")
                }
            }
        } else {
            logger.lifecycle("[frp] 内核来源: frp-source/vendor（压缩包）")
            kernels.forEach { k ->
                logger.lifecycle("[frp] ${k.version} ${k.zipFile.name}: ${k.zipFile.length() / 1024 / 1024} MB")
            }
        }
    }
}

tasks.named("preBuild") { dependsOn(checkFrpLibs) }

// merge*JniLibFolders / merge*NativeLibs 必须在解包之后读取 jniLibs 源目录
tasks.matching { it.name.startsWith("merge") && (it.name.contains("JniLibFolders") || it.name.contains("NativeLibs")) }
    .configureEach { dependsOn(unpackFrpNative) }
