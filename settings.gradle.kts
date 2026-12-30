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
include(":core:keys")
include(":core:security")
include(":feature:session")
include(":feature:keys")
include(":feature:sftp")
include(":terminal:emulator")
include(":terminal:view")
include(":feature:servers")

include(":core:ui")
