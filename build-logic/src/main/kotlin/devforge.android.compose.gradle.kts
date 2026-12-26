import com.android.build.api.dsl.LibraryExtension

plugins {
    id("devforge.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

extensions.configure<LibraryExtension> {
    buildFeatures.compose = true
}

dependencies {
    "implementation"(platform(catalog.library("compose-bom")))
    "implementation"(catalog.library("compose-ui"))
    "implementation"(catalog.library("compose-material3"))
    "implementation"(catalog.library("compose-material-icons"))
    "implementation"(catalog.library("compose-ui-tooling-preview"))
    "debugImplementation"(catalog.library("compose-ui-tooling"))
}
