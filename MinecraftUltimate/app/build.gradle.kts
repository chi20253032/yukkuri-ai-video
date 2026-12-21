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
        versionName = "3.0." + ((System.getenv("RUN_NUMBER")?.toIntOrNull() ?: 18) - 18)
    }
    // Release key kept in the repository (signing/) so every build, local or CI, has the same signature.
    val ksFile = System.getenv("KS_FILE") ?: rootProject.file("signing/release.jks").takeIf { it.exists() }?.path
    val ksPass = System.getenv("KS_PASS") ?: rootProject.file("signing/password.txt").takeIf { it.exists() }?.readText()?.trim()
    signingConfigs {
        if (ksFile != null) create("release") {
            storeFile = file(ksFile)
            storePassword = ksPass
            keyAlias = "mcultimate"
            keyPassword = ksPass
        }
    }
    buildTypes {
        // Fixed release key so updates install over the previous version.
        release { isMinifyEnabled = true; isShrinkResources = true; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro"); signingConfig = signingConfigs.getByName(if (ksFile != null) "release" else "debug") }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17"; freeCompilerArgs += listOf("-Xlambdas=class", "-Xsam-conversions=class") }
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
    listOf("part", "step", "from", "to", "out", "every").forEach { k -> System.getProperty(k)?.let { systemProperty(k, it) } }
    maxHeapSize = "2g"
}
