import com.android.build.gradle.internal.api.BaseVariantOutputImpl
import java.io.FileInputStream
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

val signingPropsFile = File(
    System.getenv("KAPSULA_SIGNING_PROPS")
        ?: "${System.getProperty("user.home")}/.config/kapsula/signing.properties"
)
val signingProps = Properties().apply {
    if (signingPropsFile.exists()) {
        FileInputStream(signingPropsFile).use { load(it) }
    }
}

val buildConfigPropsFile = System.getenv("KAPSULA_BUILD_CONFIG")
    ?.takeIf { it.isNotBlank() }
    ?.let { File(it) }
    ?.takeIf { it.exists() }
    ?: File("${System.getProperty("user.home")}/.config/kapsula/build-config.properties")
val buildConfigProps = Properties().apply {
    if (buildConfigPropsFile.exists()) {
        FileInputStream(buildConfigPropsFile).use { load(it) }
    }
}
val cloudServerUrl = buildConfigProps.getProperty("cloudServerUrl")
    ?.trim()
    ?.takeIf { it.isNotBlank() }
    ?: "https://cloud.kapsula-notes.ru"
val escapedCloudServerUrl = cloudServerUrl
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")

android {
    namespace = "app.kapsula"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.kapsula"
        minSdk = 26
        targetSdk = 35
        versionCode = 39
        versionName = "1.20.0"
        buildConfigField("String", "CLOUD_SERVER_URL", "\"$escapedCloudServerUrl\"")
    }

    signingConfigs {
        if (signingProps.containsKey("storeFile")) {
            create("release") {
                storeFile = File(signingProps.getProperty("storeFile"))
                storePassword = signingProps.getProperty("storePassword")
                keyAlias = signingProps.getProperty("keyAlias")
                keyPassword = signingProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (signingConfigs.findByName("release") != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    applicationVariants.all {
        if (buildType.name == "release") {
            outputs.all {
                (this as? BaseVariantOutputImpl)?.outputFileName = "kapsula-v${defaultConfig.versionName}.apk"
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.fragment.ktx)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.documentfile)
    implementation(libs.okhttp)
    implementation(libs.firebase.messaging)

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.13")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("androidx.test.ext:junit:1.1.5")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
