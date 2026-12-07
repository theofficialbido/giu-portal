plugins {
    alias(libs.plugins.giu.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "app.giuportal.core.ui"
    buildFeatures { compose = true }
}

dependencies {
    api(project(":core:model"))
    api(platform(libs.compose.bom))
    api(libs.compose.ui)
    api(libs.compose.material3)
    api(libs.compose.material.icons)
    api(libs.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    api(libs.androidx.browser)
    debugImplementation(libs.compose.ui.tooling)
}
