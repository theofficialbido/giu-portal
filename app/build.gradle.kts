plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// Release signing: set RELEASE_STORE_FILE, RELEASE_STORE_PASSWORD, RELEASE_KEY_ALIAS and RELEASE_KEY_PASSWORD (as
// environment variables or Gradle properties). If any is missing, the release build falls back to the debug key,
// so anyone can still build and install it.
fun signingValue(name: String): String? =
    (providers.gradleProperty(name).orNull ?: System.getenv(name))?.takeIf { it.isNotBlank() }

val releaseSigning =
    listOf("RELEASE_STORE_FILE", "RELEASE_STORE_PASSWORD", "RELEASE_KEY_ALIAS", "RELEASE_KEY_PASSWORD")
        .associateWith { signingValue(it) }
        .takeIf { values -> values.values.all { it != null } }

val updateRepo: String =
    providers
        .gradleProperty("updateRepo")
        .orElse("theofficialbido/giu-portal")
        .get()
        .also {
            require(
                Regex("""[A-Za-z0-9-]{1,39}/[A-Za-z0-9._-]{1,100}""").matches(it),
            ) { "updateRepo must be owner/repo" }
        }

android {
    namespace = "app.giuportal"
    compileSdk = 37

    defaultConfig {
        applicationId = "app.giuportal"
        minSdk = 29
        targetSdk = 37
        versionCode = 110
        versionName = "1.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Where the in-app updater looks for releases (GitHub owner/repo). A fork sets -PupdateRepo=you/your-fork.
        buildConfigField("String", "UPDATE_REPO", "\"$updateRepo\"")
    }

    signingConfigs {
        releaseSigning?.let { values ->
            create("release") {
                storeFile = file(values.getValue("RELEASE_STORE_FILE")!!)
                storePassword = values.getValue("RELEASE_STORE_PASSWORD")
                keyAlias = values.getValue("RELEASE_KEY_ALIAS")
                keyPassword = values.getValue("RELEASE_KEY_PASSWORD")
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            isDebuggable = true
        }
        release {
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // The release key when all RELEASE_* values are set, otherwise the debug key.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            // No native debug symbols, no build-time paths: helps the reproducible-build check.
            vcsInfo.include = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes +=
            setOf("META-INF/*.version", "META-INF/versions/9/OSGI-INF/MANIFEST.MF", "DebugProbesKt.bin")
        jniLibs.useLegacyPackaging = false
    }

    dependenciesInfo {
        // The signing block with dependency metadata is only readable by Google Play; this APK is sideloaded.
        includeInApk = false
        includeInBundle = false
    }

    lint {
        lintConfig = rootProject.file("config/lint/lint.xml")
        abortOnError = true
        checkDependencies = true
        checkReleaseBuilds = true
        sarifReport = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:ui"))
    implementation(project(":core:data"))
    implementation(project(":core:security"))
    implementation(project(":core:network"))
    implementation(project(":feature:home"))
    implementation(project(":feature:portal"))
    implementation(project(":feature:cms"))
    implementation(project(":feature:settings"))
    implementation(project(":widget"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.fragment)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.browser)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    // The app plants a Timber tree in debug builds only (src/debug DebugTools). Timber itself still ships in release
    // through core:data, which logs with it; with no tree planted those calls do nothing.
    debugImplementation(libs.timber)

    testImplementation(libs.junit4)
    testImplementation(libs.truth)
    testImplementation(libs.robolectric)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.espresso)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.hilt.android.testing)
    kspAndroidTest(libs.hilt.compiler)
}
