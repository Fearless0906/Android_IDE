plugins {
    id("devforge.android.library")
    id("devforge.android.hilt")
    id("org.jetbrains.kotlin.plugin.serialization")
}

dependencies {
    api(project(":domain"))
    implementation(libs.serialization.json)
    implementation(project(":core:database"))
    implementation(project(":core:filesystem"))

    androidTestImplementation(project(":core:database"))
    androidTestImplementation(testFixtures(project(":core:filesystem")))
}
