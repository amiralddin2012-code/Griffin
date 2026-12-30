plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "com.xcleaner.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.griffin.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }
    flavorDimensions += "brand"
    productFlavors {
        create("emerald") { dimension = "brand"; applicationIdSuffix = ".emerald" }
        create("ocean") { dimension = "brand" }
        create("amber") { dimension = "brand"; applicationIdSuffix = ".amber" }
        create("crimson") { dimension = "brand"; applicationIdSuffix = ".crimson" }
    }
    buildFeatures { compose = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
