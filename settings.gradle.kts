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
rootProject.name = "151-art"
include(":app")
// 151 Editor per PC (#r3kp Fase 2, strada B): la stessa logica del telefono, finestra vera
include(":pc")
