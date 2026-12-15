pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("androidx[.].*")
                includeGroupByRegex("com[.]android.*")
                includeGroupByRegex("com[.]google[.]android.*")
                includeGroupByRegex("com[.]google[.]firebase.*")
                includeGroupByRegex("com[.]google[.]mlkit.*")
                includeGroupByRegex("com[.]google[.]testing.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google {
            content {
                includeGroupByRegex("androidx[.].*")
                includeGroupByRegex("com[.]android.*")
                includeGroupByRegex("com[.]google[.]android.*")
                includeGroupByRegex("com[.]google[.]firebase.*")
                includeGroupByRegex("com[.]google[.]mlkit.*")
                includeGroupByRegex("com[.]google[.]testing.*")
            }
        }
        mavenCentral()
    }
}
rootProject.name = "Pudinzinho"
include(":app", ":core")
