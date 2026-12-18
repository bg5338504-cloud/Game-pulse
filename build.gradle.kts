plugins {
    id("com.android.application") version "8.7.3"
    id("org.jetbrains.kotlin.android") version "2.0.21"
}
android {
    namespace = "dev.gamepulse"
    compileSdk = 35
    defaultConfig {
        applicationId = "dev.gamepulse.meter"
        minSdk = 30
        targetSdk = 35
        versionCode = 6
        versionName = "0.6"
    }
}
dependencies { testImplementation("junit:junit:4.13.2") }
dependencies {
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
}
