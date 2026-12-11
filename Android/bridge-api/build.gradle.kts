plugins {
    id("com.android.library")
}

android {
    namespace = "dev.ygkali.vocalchat.bridge"
    compileSdk = 37
    defaultConfig { minSdk = 30 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}
