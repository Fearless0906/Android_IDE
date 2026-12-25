plugins {
    id("devforge.android.feature")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val monaco: Configuration by configurations.creating { isTransitive = false }

val prepareMonacoAssets = tasks.register<PrepareMonacoAssets>("prepareMonacoAssets") {
    archive.from(monaco)
    integrity.set(
        "sha512-Lj5hlfT4zdM5GSG9VxTHslWnwibGBvO6d9Mq/+9zmb1CkTZnib4+uAZUKl1zg+tMHRgY2OGax6hHKZNBtldR1g==",
    )
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(
            prepareMonacoAssets,
            PrepareMonacoAssets::outputDirectory,
        )
    }
}

dependencies {
    monaco(variantOf(libs.monaco.editor) { artifactType("tgz") })

    implementation(libs.androidx.webkit)
    implementation(libs.serialization.json)

    testImplementation(testFixtures(project(":domain")))
}
