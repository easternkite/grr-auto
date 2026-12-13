plugins {
    id("weft.kmp-library")
    id("weft.ui")
    id("weft.koin")
    id("weft.target-android")
}

kotlin {
    sourceSets {
        commonTest.dependencies { implementation(kotlin("test")) }
        commonMain.dependencies {
            implementation(libs.weft.core)
            implementation(libs.weft.designsystem.montage)
            implementation(libs.compose.preview)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.compose.foundation)
            implementation(libs.compose.ui)
            implementation(libs.navigation3.ui)
            implementation(libs.weft.navigation)
            implementation(project(":core:network"))
            implementation(libs.koin.annotations)
            implementation(libs.koin.core)
            implementation(libs.compose.runtime)
        }
    }
}
