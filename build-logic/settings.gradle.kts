pluginManagement {
  repositories {
    gradlePluginPortal()
    google()
    // r58: Google's Maven Central mirror first; Central itself answered 429 to GitHub runners (CI 50137737967,
    // device run 50211307953) and Gradle then disables it for the whole build. Same artifacts, same checksums.
    maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralMirror" }
    mavenCentral()
  }
}
dependencyResolutionManagement {
  repositories {
    google()
    // r58: Google's Maven Central mirror first; Central itself answered 429 to GitHub runners (CI 50137737967,
    // device run 50211307953) and Gradle then disables it for the whole build. Same artifacts, same checksums.
    maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralMirror" }
    mavenCentral()
  }
  versionCatalogs { create("libs") { from(files("../gradle/libs.versions.toml")) } }
}
rootProject.name = "build-logic"
