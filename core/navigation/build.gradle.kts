plugins {
    alias(libs.plugins.flixclusive.library)
    alias(libs.plugins.flixclusive.testing)
    alias(libs.plugins.flixclusive.destinations)
}

android {
    namespace = "com.flixclusive.core.navigation"
}

dependencies {
    implementation(libs.stubs.model.provider)
    implementation(libs.stubs.model.media)
}
