plugins {
    alias(libs.plugins.flixclusive.library)
    alias(libs.plugins.flixclusive.testing)
    alias(libs.plugins.flixclusive.destinations)
    alias(libs.plugins.flixclusive.hilt)
}

android {
    namespace = "com.flixclusive.core.navigation"
}

dependencies {
    implementation(libs.stubs.model.provider)
    implementation(libs.stubs.model.media)
}
