plugins {
    alias(libs.plugins.giu.android.library)
}

android {
    namespace = "app.giuportal.core.security"
}

dependencies {
    implementation(libs.androidx.core.ktx)
    api(libs.androidx.biometric)
    api(libs.androidx.fragment)
    implementation(libs.kotlinx.coroutines.android)
}
