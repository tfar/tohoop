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
    }
}

rootProject.name = "tohoop"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

include(":androidApp")
include(":desktopApp")
include(":composeApp")
include(":core:model")
include(":core:sync")
include(":core:webdav")
include(":core:testing")
include(":core:ui")
include(":core:data")
include(":feature:onboarding")
include(":feature:lists")
include(":feature:tasks")
include(":feature:people")
include(":feature:stats")
include(":feature:settings")
include(":feature:onboarding-presentation")
include(":feature:lists-presentation")
include(":feature:tasks-presentation")
include(":feature:people-presentation")
include(":feature:stats-presentation")
include(":feature:settings-presentation")
include(":shared-apple")
