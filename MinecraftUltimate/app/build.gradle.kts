plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "com.mintplay.mcultimate"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.mintplay.mcultimate"
        minSdk = 24
        targetSdk = 35
        versionCode = (System.getenv("RUN_NUMBER")?.toIntOrNull() ?: 1) + 100
        versionName = "2.0." + ((System.getenv("RUN_NUMBER")?.toIntOrNull() ?: 9) - 9)
    }
    val ksFile = System.getenv("KS_FILE")
    signingConfigs {
        if (ksFile != null) create("release") {
            storeFile = file(ksFile)
            storePassword = System.getenv("KS_PASS")
            keyAlias = "mcultimate"
            keyPassword = System.getenv("KS_PASS")
        }
    }
    buildTypes {
        // Fixed release key on CI so updates install over the previous version; local builds fall back to debug.
        release { isMinifyEnabled = false; signingConfig = signingConfigs.getByName(if (ksFile != null) "release" else "debug") }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    testOptions { unitTests.isReturnDefaultValues = true }
    androidResources { noCompress += listOf("html", "js") }
}
dependencies {
    val bom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(bom)
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.core:core-ktx:1.15.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
tasks.withType<Test>().configureEach {
    listOf("part", "step", "from", "to", "out").forEach { k -> System.getProperty(k)?.let { systemProperty(k, it) } }
    maxHeapSize = "2g"
}
