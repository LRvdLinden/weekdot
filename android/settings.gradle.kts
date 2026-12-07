pluginManagement {
    repositories {
        google()
        // Google's mirror of Maven Central first: Maven Central itself sometimes answers 429 (too many requests)
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Google's mirror of Maven Central first: Maven Central itself sometimes answers 429 (too many requests)
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
    }
}
rootProject.name = "Weekdot"
include(":app")
