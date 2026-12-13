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

rootProject.name = "NVictAuth"
// De build van het Windows-programma op de pc (tools/build_windows.py) slaat de Android-app over: daarvoor is de
// Android SDK dan niet nodig.
if (System.getenv("NVICT_DESKTOP_ONLY") == null) include(":core", ":app", ":desktop") else include(":core", ":desktop")
