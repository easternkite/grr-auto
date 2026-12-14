plugins {
    id("weft.android-app")
}

android {
    namespace = "run.thespot.grrauto.android"
    defaultConfig {
        applicationId = "run.thespot.grrauto"
        targetSdk = 36
        versionCode = 3
        versionName = "0.3.0"
    }
    buildTypes.getByName("release") {
        isMinifyEnabled = true
        isShrinkResources = true
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
}
dependencies {
    implementation(libs.weft.core)
    implementation(libs.koin.core)
    implementation(project(":composeApp"))
    implementation(project(":core:network"))
    implementation(libs.androidx.activity.compose)
}
