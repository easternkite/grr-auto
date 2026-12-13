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
            implementation(libs.compose.preview)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.coroutines.core)
            implementation(project(":core:network"))
            implementation(project(":feature:home"))
            implementation(libs.weft.designsystem.montage)
            implementation(libs.weft.navigation)
            implementation(libs.navigation3.ui)
            implementation(libs.lifecycle.viewmodel.navigation3)
            implementation(libs.koin.core)
            implementation(libs.koin.annotations)
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.ui)
        }
    }
}
