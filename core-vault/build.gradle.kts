plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "ir.brouzb.bzip.vault"
    compileSdk = 36

    defaultConfig {
        minSdk = 29
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
}

tasks.configureEach {
    if (name == "extractReleaseAnnotations") enabled = false
}
