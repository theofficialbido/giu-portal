buildscript {
    dependencies {
        constraints {
            // The Android Gradle plugin's own Guava, for the same reason as in `subprojects` below.
            classpath(libs.guava)
        }
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.room) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.ktlint) apply false
}

subprojects {
    apply(plugin = "io.gitlab.arturbosch.detekt")
    apply(plugin = "org.jlleitschuh.gradle.ktlint")

    extensions.configure<io.gitlab.arturbosch.detekt.extensions.DetektExtension> {
        buildUponDefaultConfig = true
        config.setFrom(rootProject.file("config/detekt/detekt.yml"))
        // Findings that predate the public release; new code must stay clean.
        baseline = file("detekt-baseline.xml")
        parallel = true
    }
    // detekt 1.23 embeds the Kotlin 2.0 compiler. Without this, Gradle would align it to the project's Kotlin version
    // and detekt would refuse to run.
    configurations.matching { it.name == "detekt" }.configureEach {
        resolutionStrategy.eachDependency {
            if (requested.group == "org.jetbrains.kotlin") useVersion("2.0.21")
        }
    }
    // Media3, Hilt, Robolectric, Truth and Android lint ask for Guava versions with CVE-2026-102554. Remove once they
    // all ask for a fixed one.
    configurations.configureEach {
        resolutionStrategy.eachDependency {
            if (requested.group == "com.google.guava" && requested.name == "guava") {
                useVersion(rootProject.libs.versions.guava.get())
                because("CVE-2026-102554 is fixed in 33.7.2")
            }
        }
    }
    extensions.configure<org.jlleitschuh.gradle.ktlint.KtlintExtension> {
        version.set(rootProject.libs.versions.ktlint)
        android.set(true)
        filter { exclude { it.file.path.contains("build${File.separator}generated") } }
    }
    // Every Compose module shares one list of types to treat as stable (see the file for why each is there).
    plugins.withId("org.jetbrains.kotlin.plugin.compose") {
        extensions.configure<org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradlePluginExtension> {
            stabilityConfigurationFiles.add(
                rootProject.layout.projectDirectory.file("config/compose/stability_config.conf"),
            )
        }
    }
}
