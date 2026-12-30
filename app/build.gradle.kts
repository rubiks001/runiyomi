import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.compose")
}

kotlin {
    jvm { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
    android {
        namespace = "website.rubiks.runiyomi.shared"
        compileSdk { version = release(37) { minorApiLevel = 1 } }
        minSdk = 24
    }
    sourceSets {
        commonMain.dependencies {
            api(project(":core"))
            api(compose.foundation)
            api(compose.material3)
            implementation("io.coil-kt.coil3:coil-compose:3.7.0")
        }
        jvmMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.11.0")
        }
        jvmTest.dependencies {
            implementation(kotlin("test"))
            implementation(compose.desktop.uiTestJUnit4)
        }
    }
}

compose.desktop.application {
    mainClass = "website.rubiks.runiyomi.app.MainKt"
    nativeDistributions {
        targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
        packageName = "Runiyomi"
        packageVersion = "1.0.0"
    }
}

tasks.withType<Test>().configureEach {
    providers.gradleProperty("screenshots").orNull?.let { systemProperty("runiyomi.screenshots", it) }
}
