plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val previewSigning = providers.gradleProperty("htiebaPreviewSigning").orNull == "true"
val managedSigning = providers.gradleProperty("htiebaManagedSigning").orNull == "true"
require(!(previewSigning && managedSigning)) { "Choose only one HTieba signing mode." }

android {
    namespace = "dev.hydrogen.tieba"
    compileSdk = 36
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "dev.hydrogen.tieba"
        minSdk = 26
        targetSdk = 36
        versionCode = 79
        versionName = "1.1.1"
    }

    buildFeatures { compose = true; buildConfig = true }
    if (managedSigning) {
        signingConfigs.create("managedRelease") {
            fun secret(name: String): String = providers.environmentVariable(name).orNull
                ?.takeIf { it.isNotBlank() } ?: error("Missing signing environment variable $name")
            val keyStore = file(secret("HTIEBA_KEYSTORE"))
            require(keyStore.isFile) { "HTIEBA_KEYSTORE must be an existing file." }
            require(!keyStore.canonicalFile.toPath().startsWith(rootProject.projectDir.canonicalFile.toPath())) {
                "Keep the managed keystore outside the source tree."
            }
            storeFile = keyStore
            storePassword = secret("HTIEBA_STORE_PASSWORD")
            keyAlias = secret("HTIEBA_KEY_ALIAS")
            keyPassword = secret("HTIEBA_KEY_PASSWORD")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            when {
                previewSigning -> signingConfig = signingConfigs.getByName("debug")
                managedSigning -> signingConfig = signingConfigs.getByName("managedRelease")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(21)
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

// Launch JUnit directly from Python's Unicode-aware process arguments on
// Windows. Gradle's worker @argfile loses this project's Chinese path.
tasks.register("exportDebugTestClasspath") {
    dependsOn("compileDebugUnitTestKotlin", "bundleDebugClassesToRuntimeJar", "processDebugUnitTestJavaRes")
    doLast {
        val tests = tasks.named<org.gradle.api.tasks.testing.Test>("testDebugUnitTest").get()
        file("build/theme-test-classpath.txt").writeText(tests.classpath.asPath)
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("com.google.re2j:re2j:1.8")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jsoup:jsoup:1.21.2")
    implementation("top.yukonga.miuix.kmp:miuix-android:0.5.2")
    implementation("io.coil-kt.coil3:coil-compose:3.3.0")
    implementation("io.coil-kt.coil3:coil-gif:3.3.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.3.0")
    implementation("androidx.media3:media3-exoplayer:1.8.0")
    implementation("androidx.media3:media3-ui:1.8.0")
    implementation("androidx.media3:media3-exoplayer-hls:1.8.0")
    implementation("me.saket.telephoto:zoomable-image-coil3:0.19.0")
    implementation("me.saket.telephoto:flick:0.19.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
