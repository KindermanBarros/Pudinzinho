pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("androidx[.].*")
                includeGroupByRegex("com[.]android.*")
                includeGroupByRegex("com[.]google[.]android.*")
                includeGroupByRegex("com[.]google[.]testing.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google {
            content {
                includeGroupByRegex("androidx[.].*")
                includeGroupByRegex("com[.]android.*")
                includeGroupByRegex("com[.]google[.]android.*")
                includeGroupByRegex("com[.]google[.]testing.*")
            }
        }
        mavenCentral()
    }
}
rootProject.name = "Pudinzinho"
include(":app", ":core")
