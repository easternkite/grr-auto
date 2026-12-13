import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.kotlin.plugin.serialization")
}

kotlin {
    jvmToolchain(17)

    android {
        withHostTest { isReturnDefaultValues = true }
        namespace = "run.thespot" + project.path.replace(":", ".").replace("-", ".")
        compileSdk = providers.gradleProperty("android.compileSdk").orElse("36").get().toInt()
        minSdk = providers.gradleProperty("android.minSdk").orElse("26").get().toInt()

        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }
}
