plugins {
    id("com.android.application") version "8.7.3"
    id("org.jetbrains.kotlin.android") version "2.0.21"
}
android {
    namespace = "dev.gamepulse"
    compileSdk = 35
    defaultConfig {
        applicationId = "dev.gamepulse.hub"
        minSdk = 30
        targetSdk = 35
        versionCode = 5
        versionName = "0.5"
    }
}
dependencies { testImplementation("junit:junit:4.13.2") }
