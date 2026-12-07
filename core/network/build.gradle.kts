// Pure JVM library (no Android dependencies), so the NTLM and HTTP client can be unit tested on the JVM.
plugins {
    alias(libs.plugins.giu.jvm.library)
}

dependencies {
    api(libs.okhttp)
    api(libs.kotlinx.coroutines.core)
    implementation(libs.bouncycastle.prov)

    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.okhttp.tls)
    testImplementation(libs.kotlinx.coroutines.test)
}
