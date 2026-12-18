plugins {
    id("com.android.application") version "8.7.3"
    id("org.jetbrains.kotlin.android") version "2.0.21"
}
android {
    namespace = "dev.gamepulse"
    compileSdk = 35
    defaultConfig {
        applicationId = "dev.gamepulse"
        minSdk = 30
        targetSdk = 35
        versionCode = 4
        versionName = "0.4"
    }
}
dependencies { testImplementation("junit:junit:4.13.2") }
