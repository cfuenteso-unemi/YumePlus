pluginManagement {
  // Item 59: the jsoup doctype bytecode fix (an included build so it shares AGP's classloader).
  includeBuild("build-logic")
  repositories {
    google {
      content {
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
        includeGroupByRegex("androidx.*")
      }
    }
    // r58: Google's Maven Central mirror first; Central itself answered 429 to GitHub runners (CI 50137737967,
    // device run 50211307953) and Gradle then disables it for the whole build. Same artifacts, same checksums.
    maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralMirror" }
    mavenCentral()
    gradlePluginPortal()
  }
}

plugins { id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0" }

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    // r58: Google's Maven Central mirror first; Central itself answered 429 to GitHub runners (CI 50137737967,
    // device run 50211307953) and Gradle then disables it for the whole build. Same artifacts, same checksums.
    maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralMirror" }
    mavenCentral()
    // CloudStream extension API (and its NiceHttp / NewPipeExtractor deps) is published on JitPack.
    maven("https://jitpack.io") {
      content {
        includeGroup("com.github.recloudstream.cloudstream")
        includeGroup("com.github.Blatzar")
        includeGroup("com.github.mihonapp") // injekt (Aniyomi / Mihon extensions)
        includeGroup("com.github.teamnewpipe")
        includeGroupByRegex("com\\.github\\.TeamNewPipe.*")
      }
    }
  }
}

rootProject.name = "YumePlus"

include(":app")
// G12 X2: cold-start Macrobenchmark + baseline profile generator for the R8 preview build.
include(":benchmark")
include(":core-common")
include(":core-error")
include(":core-circuit-breaker")
include(":core-diagnostics")
include(":core-metrics")
include(":core-network")
