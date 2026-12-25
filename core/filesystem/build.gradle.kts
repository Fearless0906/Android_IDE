plugins {
    id("devforge.android.library")
    id("devforge.android.hilt")
}

android {
    // TestDocumentsProvider is shared with the repository tests in :data.
    testFixtures.enable = true

    // The storage contract runs against local files on the JVM and against SAF on a device.
    sourceSets {
        getByName("test").kotlin.directories.add("src/sharedTest/kotlin")
        getByName("androidTest").kotlin.directories.add("src/sharedTest/kotlin")
    }
}

dependencies {
    api(project(":core:common"))
    api(project(":core:security"))
}
