plugins {
    id("devforge.jvm.library")
    `java-test-fixtures`
}

dependencies {
    api(project(":core:security"))
    testFixturesImplementation(libs.coroutines.core)
}
