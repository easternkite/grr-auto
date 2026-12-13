plugins {
    id("com.android.application")

    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "run.thespot" + project.path.replace(":", ".").replace("-", ".")
    compileSdk = providers.gradleProperty("android.compileSdk").orElse("36").get().toInt()

    defaultConfig {
        minSdk = providers.gradleProperty("android.minSdk").orElse("26").get().toInt()
    }
}
