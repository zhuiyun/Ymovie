import java.security.KeyStore
import java.security.cert.X509Certificate

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

fun signingValue(name: String) =
    providers.gradleProperty(name).orElse(providers.environmentVariable(name)).orNull?.takeIf { it.isNotBlank() }

val releasePath = signingValue("YMOVIE_KEYSTORE")
val releaseAlias = signingValue("YMOVIE_KEY_ALIAS")
val releaseStorePassword = signingValue("YMOVIE_STORE_PASSWORD")
val releaseKeyPassword = signingValue("YMOVIE_KEY_PASSWORD")
val releaseFile = releasePath?.let { rootProject.file(it) }

val verifyReleaseKey = tasks.register("verifyReleaseKey") {
    val path = releaseFile
    val key = releaseAlias
    val secret = releaseStorePassword
    val keySecret = releaseKeyPassword
    doLast {
        val store = requireNotNull(path?.takeIf { it.isFile }) {
            "Set YMOVIE_KEYSTORE to the release keystore path. Debug signing is not allowed."
        }
        val alias = requireNotNull(key) { "Set YMOVIE_KEY_ALIAS" }
        val password = requireNotNull(secret) { "Set YMOVIE_STORE_PASSWORD" }
        requireNotNull(keySecret) { "Set YMOVIE_KEY_PASSWORD" }
        val keys = KeyStore.getInstance(store, password.toCharArray())
        val cert = keys.getCertificate(alias) as? X509Certificate
        require(keys.isKeyEntry(alias) && cert != null) { "Release key alias not found" }
        require(!alias.equals("androiddebugkey", true) &&
            !cert.subjectX500Principal.name.contains("CN=Android Debug", true)) {
            "Release cannot use an Android debug certificate"
        }
        cert.checkValidity()
    }
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(verifyReleaseKey) }

android {
    namespace = "cn.feifeiduck.ducklog"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "cn.feifeiduck.ducklog"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"

        // 在「设置 → 开发者应用」登记后填入实际值
        buildConfigField("String", "DUCKLOG_CLIENT_ID", "\"0ad81ba40c7eb194e600632a7da4a28ce5cb67c5e0f67771\"")
        buildConfigField("String", "DUCKLOG_AUTH_DOMAIN", "\"ducklog.feifeiduck.cn\"")
        buildConfigField("String", "DUCKLOG_API_DOMAIN", "\"ducklog-api.feifeiduck.cn\"")
        buildConfigField("String", "DUCKLOG_REDIRECT_URI", "\"ducklog://oauth/callback\"")
    }

    signingConfigs {
        create("release") {
            storeFile = releaseFile
            storePassword = releaseStorePassword
            keyAlias = releaseAlias
            keyPassword = releaseKeyPassword
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.window)
    implementation(libs.androidx.compose.material3.adaptive)
    implementation(libs.androidx.compose.material.icons)

    implementation(libs.androidx.window)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.browser)

    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
