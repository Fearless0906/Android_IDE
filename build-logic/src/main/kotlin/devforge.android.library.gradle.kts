import com.android.build.api.dsl.LibraryExtension

plugins {
    id("com.android.library")
}

extensions.configure<LibraryExtension> {
    configureDefaults(project)
    namespace = "com.devforge.ide" + project.path.replace(':', '.')
}

dependencies {
    "implementation"(catalog.library("coroutines-android"))
    "testImplementation"(catalog.library("junit"))
    "testImplementation"(catalog.library("coroutines-test"))
    "androidTestImplementation"(catalog.library("junit"))
    "androidTestImplementation"(catalog.library("androidx-test-core"))
    "androidTestImplementation"(catalog.library("androidx-test-runner"))
    "androidTestImplementation"(catalog.library("androidx-test-junit"))
    "androidTestImplementation"(catalog.library("coroutines-test"))
}
