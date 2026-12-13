plugins {
    `kotlin-dsl`
}

dependencies {
    implementation(libs.kotlin.gradle.plugin)
    implementation(libs.agp.gradle.plugin)
    implementation(libs.compiler.compose)
    implementation(libs.compiler.serialization)
    implementation(libs.compiler.koin)
    implementation(libs.compiler.ktorfit)
    implementation(libs.compiler.ksp)
}
