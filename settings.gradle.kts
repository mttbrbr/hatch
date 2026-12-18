pluginManagement {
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

rootProject.name = "hatch"

include(":app")
include(":core:model")
include(":core:data")
include(":core:transport")
include(":feature:session")
include(":terminal:emulator")
include(":terminal:view")
include(":feature:servers")
