import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("app.cash.sqldelight")
}

kotlin {
    jvm { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
    android {
        namespace = "website.rubiks.runiyomi.core"
        compileSdk { version = release(37) { minorApiLevel = 1 } }
        minSdk = 24
    }
    sourceSets {
        commonMain.dependencies { api("com.squareup.okio:okio:3.19.0") }
        jvmMain.dependencies { implementation("app.cash.sqldelight:sqlite-driver:2.4.1") }
        androidMain.dependencies { implementation("app.cash.sqldelight:android-driver:2.4.1") }
        jvmTest.dependencies { implementation(kotlin("test")) }
    }
}

tasks.withType<Test>().configureEach { testLogging { showStandardStreams = true } }

sqldelight {
    databases { create("RuniyomiDatabase") { packageName.set("website.rubiks.runiyomi.db") } }
}
