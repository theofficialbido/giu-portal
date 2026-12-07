// Pure JVM on purpose: every parser runs (and is fuzzed) on a plain JVM against saved fixtures.
plugins {
    alias(libs.plugins.giu.jvm.library)
}

dependencies {
    api(project(":core:model"))
    api(libs.jsoup)
    compileOnly(libs.jspecify)

    testImplementation(libs.jazzer.junit)
}

tasks.withType<Test>().configureEach {
    // Jazzer runs @FuzzTest methods as regression tests over the saved corpus unless JAZZER_FUZZ=1 is set.
    systemProperty("jazzer.instrument", "app.giuportal.parser.**")
}
