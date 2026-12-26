plugins {
    id("devforge.android.compose")
    id("devforge.android.hilt")
}

dependencies {
    "implementation"(project(":core:common"))
    "implementation"(project(":core:security"))
    "implementation"(project(":core:designsystem"))
    "implementation"(project(":domain"))
    "implementation"(catalog.library("androidx-activity-compose"))
    "implementation"(catalog.library("androidx-lifecycle-runtime-compose"))
    "implementation"(catalog.library("androidx-lifecycle-viewmodel-compose"))
    "implementation"(catalog.library("androidx-lifecycle-viewmodel-ktx"))
    "implementation"(catalog.library("androidx-hilt-lifecycle-viewmodel-compose"))
}
