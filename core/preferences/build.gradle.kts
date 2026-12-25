plugins {
    id("devforge.android.library")
    id("devforge.android.hilt")
}

dependencies {
    api(project(":domain"))
    implementation(libs.androidx.datastore.preferences)
}
