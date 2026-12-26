import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
}

dependencies {
    "implementation"(catalog.library("coroutines-core"))
    "implementation"(catalog.library("javax-inject"))
    "testImplementation"(catalog.library("junit"))
    "testImplementation"(catalog.library("coroutines-test"))
}
