pluginManagement {
  // Resolve the official Kotlin implementation directly if the portal marker is unavailable.
  resolutionStrategy {
    eachPlugin {
      if (requested.id.id == "org.jetbrains.kotlin.plugin.compose") {
        useModule("org.jetbrains.kotlin:compose-compiler-gradle-plugin:${requested.version}")
      }
    }
  }
  repositories {
    google {
      content {
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
        includeGroupByRegex("androidx.*")
      }
    }
    mavenCentral()
    gradlePluginPortal()
  }
}

// Use the JDK supplied by the build environment (JDK 21 in CI).
dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    mavenCentral()
  }
}

rootProject.name = "Open browser"

include(":app")
