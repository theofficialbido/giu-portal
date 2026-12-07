plugins {
    alias(libs.plugins.giu.android.feature)
}

android {
    namespace = "app.giuportal.feature.settings"
}

dependencies {
    implementation(libs.androidx.browser)
}
