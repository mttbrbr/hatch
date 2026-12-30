plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "app.hatch"
    compileSdk = 37

    defaultConfig {
        applicationId = "app.hatch"
        minSdk = 30
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    // Release key lives outside the repo; properties come from ~/.gradle/gradle.properties.
    val storeFilePath = providers.gradleProperty("HATCH_RELEASE_STORE_FILE").orNull
    signingConfigs {
        if (storeFilePath != null) create("release") {
            storeFile = file(storeFilePath)
            storePassword = providers.gradleProperty("HATCH_RELEASE_STORE_PASSWORD").get()
            keyAlias = providers.gradleProperty("HATCH_RELEASE_KEY_ALIAS").get()
            keyPassword = providers.gradleProperty("HATCH_RELEASE_STORE_PASSWORD").get()
        }
    }

    buildTypes {
        release {
            // Not debuggable; no shrinking so sshj/BouncyCastle reflection keeps working.
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":core:data"))
    implementation(project(":core:transport"))
    implementation(project(":feature:servers"))
    implementation(project(":feature:session"))
    implementation(project(":feature:keys"))
    implementation(project(":feature:sftp"))
    implementation(project(":core:security"))
    implementation(project(":core:ui"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.compose.material.icons)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    debugImplementation(libs.compose.ui.tooling)
}
