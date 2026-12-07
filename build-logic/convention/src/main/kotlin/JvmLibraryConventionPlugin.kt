import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension

/** Pure-JVM module (no Android dependency), tested with JUnit 5. */
class JvmLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("org.jetbrains.kotlin.jvm")

        extensions.configure<KotlinJvmProjectExtension> { jvmToolchain(AndroidConfig.JVM_TOOLCHAIN) }

        tasks.withType<Test>().configureEach { useJUnitPlatform() }

        dependencies {
            add("testImplementation", platform(libs.lib("junit5-bom")))
            add("testImplementation", libs.lib("junit5-jupiter"))
            add("testImplementation", libs.lib("junit5-params"))
            add("testImplementation", libs.lib("truth"))
            add("testRuntimeOnly", libs.lib("junit5-launcher"))
        }
    }
}
