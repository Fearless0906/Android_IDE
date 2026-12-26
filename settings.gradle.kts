pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // The Monaco editor is an npm package; Gradle fetches the published tarball
        // at build time and the app bundles it, so nothing is downloaded at runtime.
        exclusiveContent {
            forRepository {
                ivy {
                    name = "npm"
                    url = uri("https://registry.npmjs.org")
                    patternLayout { artifact("[artifact]/-/[artifact]-[revision].[ext]") }
                    metadataSources { artifact() }
                }
            }
            filter { includeGroup("npm") }
        }
    }
}

rootProject.name = "DevForge"

include(
    ":app",
    ":core:common",
    ":core:security",
    ":core:database",
    ":core:filesystem",
    ":core:preferences",
    ":core:designsystem",
    ":domain",
    ":data",
    ":feature:dashboard",
    ":feature:projects",
    ":feature:explorer",
    ":feature:editor",
    ":feature:settings",
)
