plugins {
    alias(libs.plugins.giu.android.feature)
}

android {
    namespace = "app.giuportal.feature.cms"
}

dependencies {
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.media3.okhttp)
    implementation(libs.androidx.browser)
}
