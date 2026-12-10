import com.android.build.gradle.internal.api.BaseVariantOutputImpl
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val versionProps = Properties().apply {
    val file = rootProject.file("version.properties")
    if (!file.isFile) {
        throw GradleException("Missing version.properties at ${file.absolutePath}")
    }
    file.inputStream().use { load(it) }
}

val verYear = (project.findProperty("versionYear")?.toString() ?: versionProps.getProperty("VERSION_YEAR"))
    ?.trim()?.toIntOrNull()
    ?: throw GradleException("Invalid or missing VERSION_YEAR in version.properties")
val verMonth = (project.findProperty("versionMonth")?.toString() ?: versionProps.getProperty("VERSION_MONTH"))
    ?.trim()?.toIntOrNull()
    ?.takeIf { it in 1..12 }
    ?: throw GradleException("Invalid VERSION_MONTH in version.properties (expected 1..12)")
val verBuild = (project.findProperty("versionBuild")?.toString() ?: versionProps.getProperty("VERSION_BUILD"))
    ?.trim()?.toIntOrNull()
    ?.takeIf { it in 1..99 }
    ?: throw GradleException("Invalid VERSION_BUILD in version.properties (expected 1..99)")

val computedVersionName = String.format("%04d.%02d.%d", verYear, verMonth, verBuild)
val computedVersionCode = verYear * 10000 + verMonth * 100 + verBuild

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) {
        file.inputStream().use { load(it) }
    }
}

val releaseStoreFilePath = localProps.getProperty("RELEASE_STORE_FILE")?.trim()
val releaseStoreFile = releaseStoreFilePath?.let { rootProject.file(it) }?.takeIf { it.isFile }
val releaseStorePassword = localProps.getProperty("RELEASE_STORE_PASSWORD")?.trim()
val releaseKeyAlias = localProps.getProperty("RELEASE_KEY_ALIAS")?.trim()
val releaseKeyPassword = localProps.getProperty("RELEASE_KEY_PASSWORD")?.trim()
val hasReleaseSigning = releaseStoreFile != null &&
    !releaseStorePassword.isNullOrEmpty() &&
    !releaseKeyAlias.isNullOrEmpty() &&
    !releaseKeyPassword.isNullOrEmpty()

android {
    namespace = "com.litelauncher"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.litelauncher"
        minSdk = 33
        targetSdk = 34
        versionCode = computedVersionCode
        versionName = computedVersionName
    }

    applicationVariants.all {
        val variantName = name
        outputs.all {
            val out = this as? BaseVariantOutputImpl
            if (out != null) {
                val suffix = if (variantName == "release") "" else "-$variantName"
                out.outputFileName = "lite-launcher.${computedVersionName}${suffix}.apk"
            }
        }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.recyclerview:recyclerview:1.1.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20231013")
}
