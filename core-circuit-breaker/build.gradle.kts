// 22-Dec item 74 (incremental clean architecture): a pure Kotlin/JVM core module. Core modules never depend on
// :app or on a feature; scripts/ci/module_rules.sh enforces it in CI. See README.md for the responsibility and API.
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
  alias(libs.plugins.kotlin.jvm)
}

java {
  sourceCompatibility = JavaVersion.VERSION_17
  targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
  compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
  // StateFlow is part of the public API (Breakers.states), so coroutines are an api dependency.
  api(libs.kotlinx.coroutines.core)
}
