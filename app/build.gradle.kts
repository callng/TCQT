import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.dsl.ApplicationExtension
import com.android.build.gradle.tasks.PackageApplication
import com.google.protobuf.gradle.proto
import com.owo233.tcqt.build.CompileLogShareDex
import com.owo233.tcqt.build.PrepareZygiskModule
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.protobuf)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

val androidMinSdkVersion =
    rootProject.extra["androidMinSdkVersion"] as Int
val androidTargetSdkVersion =
    rootProject.extra["androidTargetSdkVersion"] as Int
val androidCompileSdkVersion =
    rootProject.extra["androidCompileSdkVersion"] as Int
val androidCompileSdkMinorVersion =
    rootProject.extra["androidCompileSdkMinorVersion"] as Int
val androidSourceCompatibility =
    rootProject.extra["androidSourceCompatibility"] as JavaVersion
val androidTargetCompatibility =
    rootProject.extra["androidTargetCompatibility"] as JavaVersion
val androidNdkVersion =
    rootProject.extra["androidNdkVersion"] as String
val androidCmakeVersion =
    rootProject.extra["androidCmakeVersion"] as String
val appVersionName =
    rootProject.extra["appVersionName"] as String
val appVersionCode =
    rootProject.extra["appVersionCode"] as Int
val kotlinJvmTarget =
    rootProject.extra["kotlinJvmTarget"] as JvmTarget

val keystorePath: String? = System.getenv("KEYSTORE_PATH")
val groupCodeKey = providers.environmentVariable("TCQT_GROUP_KEY")
    .orElse(providers.fileContents(rootProject.layout.projectDirectory.file("telegram-bot/group.key")).asText)
    .orElse("").get().trim()
require(groupCodeKey.isEmpty() || groupCodeKey.matches(Regex("[0-9a-fA-F]{64}"))) {
    "TCQT_GROUP_KEY must be 32 bytes encoded as 64 hex digits"
}

val buildTimeDir =
    layout.buildDirectory.dir("generated/source/buildtime/main")

val generateBuildTimeSource = tasks.register("generateBuildTimeSource") {
    description = "BuildTime"

    outputs.upToDateWhen { false }

    val outputFile = buildTimeDir
        .get()
        .file("com/owo233/tcqt/data/BuildTime.kt")
        .asFile

    outputs.file(outputFile)

    doLast {
        outputFile.parentFile.mkdirs()

        val formattedTime =
            SimpleDateFormat(
                "yyyy-MM-dd HH:mm:ss",
                Locale.CHINA
            ).apply {
                timeZone = TimeZone.getTimeZone("GMT+8")
            }.format(Date())

        outputFile.writeText(
            """
            package com.owo233.tcqt.data

            object BuildTime {
                const val TIMESTAMP = "$formattedTime"
            }
            """.trimIndent()
        )
    }
}

tasks.configureEach {
    if (name.contains("Kotlin", ignoreCase = true) || name.contains("ksp", ignoreCase = true)) {
        dependsOn(generateBuildTimeSource)
    }
}

extensions.configure<ApplicationExtension> {
    namespace = "com.owo233.tcqt"
    ndkVersion = androidNdkVersion

    compileSdk {
        version = release(androidCompileSdkVersion) {
            minorApiLevel = androidCompileSdkMinorVersion
        }
    }

    defaultConfig {
        applicationId = "com.owo233.tcqt"
        minSdk = androidMinSdkVersion
        targetSdk = androidTargetSdkVersion
        versionCode = appVersionCode
        versionName = appVersionName

        ndk {
            //noinspection ChromeOsAbiSupport
            abiFilters += "arm64-v8a"
        }

        buildConfigField("String", "APP_NAME", "\"TCQT\"")
        buildConfigField("String", "OPEN_ISSUES", "\"https://github.com/callng/TCQT/issues\"")
        buildConfigField("String", "OPEN_SOURCE", "\"https://github.com/callng/TCQT\"")
        buildConfigField("String", "OPEN_UPDATES", "\"https://github.com/callng/TCQT/actions/workflows/android_ci.yml\"")
        buildConfigField("String", "TG_CHANNEL", "\"citcqt\"")
        buildConfigField("String", "TG_GROUP", "\"astcqt\"")
        buildConfigField("String", "GROUP_CODE_KEY", "\"$groupCodeKey\"")
    }

    val releaseSigning = signingConfigs.create("release") {
        if (!keystorePath.isNullOrBlank()) {
            storeFile = file(keystorePath)
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = System.getenv("KEY_ALIAS")
            keyPassword = System.getenv("KEY_PASSWORD")
        }
        enableV2Signing = true
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    flavorDimensions += "loader"
    productFlavors {
        create("xposed") {
            dimension = "loader"
            isDefault = true
            externalNativeBuild.cmake.arguments += "-DTCQT_BUILD_ZYGISK=OFF"
            externalNativeBuild.cmake.targets += listOf("tcqtmem", "tcqtrecall")
        }
        create("zygisk") {
            dimension = "loader"
            externalNativeBuild.cmake.targets += listOf("tcqtmem", "tcqtrecall", "tcqtzygisk")
        }
    }

    buildTypes {
        debug {
            if (!keystorePath.isNullOrBlank()) signingConfig = releaseSigning
        }
        release {
            signingConfig = releaseSigning
            optimization {
                enable = true
                keepRules {
                    includeDefault = false
                }
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = androidCmakeVersion
        }
    }

    @Suppress("UnstableApiUsage")
    androidResources {
        localeFilters += listOf("zh-rCN")
        additionalParameters += arrayOf(
            "--allow-reserved-package-id",
            "--package-id", "0x53"
        )
    }

    packaging {
        jniLibs {
            excludes += "**/libtcqtzygisk.so"
        }
        resources {
            excludes += "google/**"
            excludes += "kotlin/**"
            excludes += "META-INF/androidx/**"
            excludes += "META-INF/org/**"
            excludes += "META-INF/androidx*"
            excludes += "META-INF/kotlinx*"
            excludes += "WEB-INF/**"
            excludes += "DebugProbesKt.bin"
            excludes += "kotlin-tooling-metadata.json"
        }
    }

    sourceSets {
        named("debug") {
            // Compile the documented example without registering it or shipping it in release.
            kotlin.directories += rootProject.layout.projectDirectory.dir("examples").asFile.absolutePath
        }
        named("main") {
            proto {
                srcDirs("src/main/proto")
            }

            kotlin.directories += "generated/ksp/$name/kotlin"
            kotlin.directories += buildTimeDir.get().asFile.absolutePath
        }
    }

    compileOptions {
        sourceCompatibility = androidSourceCompatibility
        targetCompatibility = androidTargetCompatibility
    }
}

androidComponents.onVariants(androidComponents.selector().withFlavor("loader" to "xposed")) { variant ->
    variant.outputs.forEach { output ->
        output.outputFileName.set("${rootProject.name}-$appVersionName-${variant.buildType}.apk")
    }
}

androidComponents.onVariants { variant ->
    variant.hostTests.values.forEach { test ->
        test.configureTestTask { it.systemProperty("tcqt.test.variant", variant.name) }
    }
}

extensions.configure(KotlinAndroidProjectExtension::class.java) {
    compilerOptions {
        jvmTarget.set(kotlinJvmTarget)
        freeCompilerArgs.addAll(
            listOf(
                "-Xno-call-assertions",
                "-Xno-param-assertions",
                "-Xno-receiver-assertions"
            )
        )
    }
}

protobuf {
    protoc {
        artifact = libs.protobuf.protoc.get().toString()
    }

    generateProtoTasks {
        all().forEach { task ->
            task.builtins {
                create("java") {
                    option("lite")
                }
            }
        }
    }
}

dependencies {
    val sharedDeps = listOf(
        libs.androidx.constraintlayout,
        projects.libs.qqinterface,
    )

    sharedDeps.forEach {
        compileOnly(it)
        testImplementation(it)
    }

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test.junit)

    add("xposedCompileOnly", libs.libxposed.api)
    add("xposedCompileOnly", libs.xposed.api)

    ksp(projects.libs.processor)

    implementation(projects.libs.annotations)
    implementation(projects.libs.core)
    implementation(libs.androidx.annotation)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.core)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.documentfile)
    implementation(libs.dexkit)
    implementation(libs.dexmaker)
    implementation(libs.fastkv)
    implementation(libs.kotlinx.io.jvm)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.serialization.protobuf)
    implementation(libs.protobuf.java)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.activity)
    implementation(libs.compose.animation)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.miuix.ui)
    implementation(libs.miuix.icons.symbol)
    implementation(libs.miuix.preference)
    implementation(libs.miuix.material)
    implementation(libs.miuix.blur)
    implementation(libs.miuix.squircle)
    implementation(libs.miuix.glass)
    implementation(libs.miuix.nav)
    implementation(libs.kyant0.backdrop)
    implementation(libs.kyant0.shapes)
}

val sdkDirectory = androidComponents.sdkComponents.sdkDirectory
val buildToolsVersion = extensions.getByType<ApplicationExtension>().buildToolsVersion
val osName = providers.systemProperty("os.name").get().lowercase()
val executableSuffix = if (osName.contains("win")) ".exe" else ""
// Android NDK's macOS bundle is darwin-x86_64 (also on Apple Silicon).
val ndkHost = when { osName.contains("win") -> "windows-x86_64"; osName.contains("mac") -> "darwin-x86_64"; else -> "linux-x86_64" }
val toolDirectory = sdkDirectory.map { it.dir("build-tools/$buildToolsVersion") }

// Keep diagnostics usable even when main.apk is missing, stale or cannot load.
// Compile the same Java source without the app's dependencies or R8 output.
val compileLogShareJava = tasks.register<JavaCompile>("compileLogShareJava") {
    source("src/logshare/java/com/owo233/tcqt/loader/zygisk/LogShare.java")
    classpath = files(androidComponents.sdkComponents.bootClasspath)
    destinationDirectory.set(layout.buildDirectory.dir("log-share/classes"))
    javaCompiler.set(javaToolchains.compilerFor { languageVersion.set(JavaLanguageVersion.of(21)) })
    sourceCompatibility = "11"
    targetCompatibility = "11"
    options.encoding = "UTF-8"
}
val compileLogShareDex = tasks.register<CompileLogShareDex>("compileLogShareDex") {
    classesDirectory.set(compileLogShareJava.flatMap { it.destinationDirectory })
    platformClasspath.from(androidComponents.sdkComponents.bootClasspath)
    d8Jar.set(toolDirectory.map { it.file("lib/d8.jar") })
    javaExecutable.set(compileLogShareJava.flatMap { it.javaCompiler }.map {
        it.metadata.installationPath.file("bin/java$executableSuffix")
    })
    minSdk.set(androidMinSdkVersion)
    outputDirectory.set(layout.buildDirectory.dir("log-share/dex"))
}

androidComponents.onVariants(androidComponents.selector().withFlavor("loader" to "zygisk")) { variant ->
    val capitalized = variant.name.replaceFirstChar { it.uppercase() }
    val buildType = checkNotNull(variant.buildType)
    val typeName = buildType.replaceFirstChar { it.uppercase() }
    // XZ compresses the original DEX/resources together with the native libraries.
    variant.packaging.dex.useLegacyPackaging.set(false)
    variant.androidResources.noCompress.add("")
    variant.outputs.forEach { it.outputFileName.set("main.apk") }
    val payloadDirectory = layout.buildDirectory.dir("intermediates/zygiskPayload/$buildType")
    // AGP registers its default APK location after onVariants has returned.
    afterEvaluate {
        tasks.named<PackageApplication>("package$capitalized") {
            outputDirectory.set(payloadDirectory)
            ideModelOutputFile.set(payloadDirectory.map { it.file("output-metadata.json") })
        }
    }

    val prepare = tasks.register<PrepareZygiskModule>("prepareZygiskModule$typeName") {
        group = "zygisk"
        dependsOn("externalNativeBuild$capitalized", ":webui:assembleWebUi")
        templateDirectory.set(layout.projectDirectory.dir("src/main/zygisk-template"))
        webUiDirectory.set(rootProject.layout.projectDirectory.dir("webui/build/dist"))
        nativeLibrary.set(layout.buildDirectory.file("intermediates/cmake/${variant.name}/obj/arm64-v8a/libtcqtzygisk.so"))
        stripExecutable.set(sdkDirectory.map { it.file("ndk/$androidNdkVersion/toolchains/llvm/prebuilt/$ndkHost/bin/llvm-strip$executableSuffix") })
        logShareDex.set(compileLogShareDex.flatMap { it.outputDirectory.file("classes.dex") })
        versionName.set(appVersionName)
        versionCode.set(appVersionCode)
        outputDirectory.set(layout.buildDirectory.dir("zygisk-module-${variant.name}"))
    }
    val stagedModule = prepare.flatMap { it.outputDirectory }
    val payload = variant.artifacts.get(SingleArtifact.APK).map { it.file("main.apk") }
    val packager = rootProject.layout.projectDirectory.file("tools/package-zygisk.py")
    val suffix = if (buildType == "release") "" else "-$buildType"
    val moduleZip = layout.buildDirectory.file("outputs/zygisk/$buildType/TCQT-zygisk-$appVersionName$suffix.zip")
    val archive = tasks.register<Exec>("packageZygiskModule$typeName") {
        group = "zygisk"
        description = "Package the $buildType Zygisk module with XZ/LZMA2"
        inputs.file(packager)
        inputs.file(payload)
        inputs.dir(stagedModule)
        outputs.file(moduleZip)
        executable(if (osName.contains("win")) "python" else "python3")
        argumentProviders.add(CommandLineArgumentProvider {
            listOf(packager.asFile, stagedModule.get().asFile, payload.get().asFile, moduleZip.get().asFile)
                .map { it.absolutePath }
        })
    }
    tasks.matching { it.name == "assemble$capitalized" }.configureEach { dependsOn(archive) }
}

tasks.register("prepareZygiskModule") { group = "zygisk"; dependsOn("prepareZygiskModuleRelease") }
tasks.register("packageZygiskModule") { group = "zygisk"; dependsOn("packageZygiskModuleRelease") }
