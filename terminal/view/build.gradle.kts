plugins {
    alias(libs.plugins.android.library)
}

// Vendored from termux-app v0.118.3 (Apache-2.0), see ../NOTICE.
android {
    namespace = "com.termux.view"
    compileSdk = 37
    defaultConfig { minSdk = 30 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    api(project(":terminal:emulator"))
    implementation(libs.androidx.annotation)
}
