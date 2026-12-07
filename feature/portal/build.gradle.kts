plugins {
    alias(libs.plugins.giu.android.feature)
}

android {
    namespace = "app.giuportal.feature.portal"
}

dependencies {
    implementation(libs.androidx.browser)
}
