plugins {
    alias(libs.plugins.android.app)
    alias(libs.plugins.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "ru.mat0kz.waybill"
    compileSdk = 36

    defaultConfig {
        applicationId = "ru.mat0kz.waybill"
        minSdk = 26
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = 1
        versionName = "0.1"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    sourceSets["androidTest"].assets.srcDir("schemas")
    buildFeatures { compose = true }
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    androidTestImplementation(libs.room.testing)
    implementation(project(":domain"))
    implementation(libs.timber)
    implementation(libs.activity)
    implementation(platform(libs.compose.bom))
    implementation(libs.material3)
    implementation(libs.icons)
    implementation(libs.splashscreen)
    implementation(libs.navigation)
    implementation(libs.lifecycle.compose)
    implementation(libs.maps.android)
    implementation(libs.maps.reader)
    implementation(libs.maps.themes)
    implementation(libs.svg)
    implementation(libs.okhttp)
    testImplementation(libs.mockserver)
    testImplementation(libs.junit)
    testImplementation(libs.json)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.test)
    androidTestImplementation(libs.runner)
    androidTestImplementation(libs.androidtest)
}
