import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.sqldelight)
}

val appInfo = providers.fileContents(
    layout.projectDirectory.file("src/commonMain/kotlin/app/financialgps/AppInfo.kt"),
).asText.get()
val appVersionName = requireNotNull(Regex("VERSION_NAME = \"([^\"]+)\"").find(appInfo)).groupValues[1]
val appVersionCode = requireNotNull(Regex("VERSION_CODE = ([0-9]+)").find(appInfo)).groupValues[1].toInt()

version = appVersionName

kotlin {
    applyDefaultHierarchyTemplate()
    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    jvm()
    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs {
        browser()
        binaries.executable()
    }

    listOf(iosArm64(), iosSimulatorArm64(), iosX64()).forEach { target ->
        target.binaries.framework {
            baseName = "FinancialGPS"
            isStatic = true
        }
    }

    sourceSets {
        all {
            languageSettings.optIn("kotlin.time.ExperimentalTime")
        }

        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation(libs.compose.material3)
            implementation(libs.compose.backhandler)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.datetime)
            implementation(libs.sqldelight.runtime)
            implementation(libs.okio)
            implementation(libs.ktor.client.core)
            implementation(libs.kotlinx.serialization.json)
        }

        val sqliteNativeMain by creating {
            dependsOn(commonMain.get())
            dependencies { implementation(libs.androidx.sqlite.bundled) }
        }
        val notificationTargetMain by creating { dependsOn(commonMain.get()) }
        val syncJvmMain by creating { dependsOn(commonMain.get()) }
        val jvmMain by getting {
            dependsOn(syncJvmMain)
            dependsOn(notificationTargetMain)
            dependsOn(sqliteNativeMain)
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(libs.ktor.client.cio)
                implementation("net.sourceforge.tess4j:tess4j:5.16.0")
                implementation("org.apache.pdfbox:pdfbox:3.0.7")
                implementation("com.twelvemonkeys.imageio:imageio-webp:3.12.0")
            }
        }
        val wasmJsMain by getting {
            languageSettings.optIn("kotlin.js.ExperimentalWasmJsInterop")
            dependsOn(notificationTargetMain)
            dependencies {
                implementation("com.squareup.okio:okio-fakefilesystem:3.16.0")
                implementation(libs.ktor.client.js)
                implementation(npm("pdfjs-dist", "4.10.38"))
            }
        }
        iosMain.get().dependsOn(sqliteNativeMain)

        commonTest.dependencies {
            implementation(kotlin("test"))
        }

        wasmJsTest.dependencies {
            implementation(npm("@js-joda/timezone", "2.13.0"))
        }

        androidMain {
            dependsOn(syncJvmMain)
            dependsOn(notificationTargetMain)
            dependsOn(sqliteNativeMain)
            dependencies {
                implementation(libs.androidx.activity.compose)
                implementation(libs.androidx.core.splashscreen)
                implementation(libs.ktor.client.okhttp)
                implementation("androidx.glance:glance-appwidget:1.1.1")
                implementation("androidx.exifinterface:exifinterface:1.4.1")
                implementation("com.google.mlkit:text-recognition:16.0.1")
                implementation("com.google.zxing:core:3.5.3")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
            }
        }

        androidInstrumentedTest.dependencies {
            implementation(kotlin("test-junit"))
            implementation(libs.androidx.test.runner)
        }
    }
}

sqldelight {
    databases {
        create("FinanceDatabase") {
            packageName.set("app.financialgps.data.sql")
        }
    }
}

android {
    namespace = "app.financialgps"
    compileSdk = 36
    // Match the NDK used to build the optional JNI libraries so AGP can strip them.
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "app.financialgps"
        minSdk = 34
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    sourceSets.getByName("main").jniLibs.srcDir(layout.buildDirectory.dir("native-automation/android"))

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

compose.resources {
    packageOfResClass = "app.financialgps.resources"
}


compose.desktop {
    application {
        mainClass = "app.financialgps.DesktopAppKt"
        nativeDistributions {
            targetFormats(TargetFormat.Exe, TargetFormat.Msi, TargetFormat.Deb, TargetFormat.Rpm)
            packageName = "BudgetBuddy"
            packageVersion = appVersionName
            modules("jdk.management")
            appResourcesRootDir.set(layout.buildDirectory.dir("native-automation/desktop"))

            windows {
                iconFile.set(project.file("src/wasmJsMain/resources/favicon.ico"))
            }

            linux {
                iconFile.set(project.file("src/jvmMain/resources/budgetbuddy-icon-512x512.png"))
            }

            macOS {
                infoPlist {
                    extraKeysRawXml = """
                        <key>CFBundleURLTypes</key>
                        <array><dict>
                            <key>CFBundleURLName</key><string>app.financialgps</string>
                            <key>CFBundleURLSchemes</key><array><string>budgetbuddy</string></array>
                        </dict></array>
                    """.trimIndent()
                }
            }
        }
    }
}

// Compose packages this directory but does not track its files as inputs.
tasks.withType<AbstractJPackageTask>().configureEach {
    inputs.files(appResourcesDir)
        .withPropertyName("bundledAppResources")
        .withPathSensitivity(PathSensitivity.RELATIVE)
}

tasks.matching { it.name == "wasmJsPackageJson" || it.name == "wasmJsTestPackageJson" }.configureEach {
    inputs.property("appVersionName", appVersionName)
}

// Cache all bundled Compose assets so every screen can open after the first offline reload.
tasks.named<ProcessResources>("wasmJsProcessResources") {
    from("src/jvmMain/resources/ocr") { into("ocr") }
    dependsOn(rootProject.tasks.named("kotlinWasmNpmInstall"))
    from(rootProject.layout.buildDirectory.dir("wasm/node_modules/pdfjs-dist/legacy/build")) {
        include("pdf.min.mjs", "pdf.worker.min.mjs")
        into("pdf")
    }
    from(rootProject.layout.buildDirectory.file("wasm/node_modules/pdfjs-dist/LICENSE")) { into("pdf") }
    inputs.property("appVersionName", appVersionName)
    doLast {
        val manifest = destinationDir.resolve("manifest.json").readText()
        check(Regex("\"version\"\\s*:\\s*\"${Regex.escape(appVersionName)}\"").containsMatchIn(manifest)) {
            "Web manifest version must match AppInfo.VERSION_NAME."
        }
        val serviceWorker = destinationDir.resolve("offline.js").readText()
        check("\"budgetbuddy-app-v$appVersionName\"" in serviceWorker) {
            "Web offline cache version must match AppInfo.VERSION_NAME."
        }
        val offlineAssets = listOf("composeResources", "ocr", "icons", "pdf").asSequence()
            .flatMap { destinationDir.resolve(it).walkTopDown() }
            .filter { it.isFile }
            .map { it.relativeTo(destinationDir).invariantSeparatorsPath }
        destinationDir.resolve("offline-assets.txt").writeText(offlineAssets.sorted().joinToString("\n", postfix = "\n"))
    }
}
