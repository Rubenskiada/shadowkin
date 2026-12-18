// Pure Kotlin/JVM: hand features, shape classifier, shadow geometry and creature motion.
// No Android or PICO dependencies, so every piece runs in fast JVM unit tests.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11) }
}

dependencies {
    testImplementation(kotlin("test"))
}
