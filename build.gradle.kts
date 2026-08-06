plugins {
    id("com.android.application") version "8.5.2"
    kotlin("android") version "2.0.21"
}

android {
    namespace = "mark.mobile"
    compileSdk = 35

    defaultConfig {
        applicationId = "mark.mobile"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    sourceSets {
        getByName("main") {
            manifest.srcFile("android/AndroidManifest.xml")
            java.srcDirs(
                "src/domain",
                "src/application",
                "src/adapters",
                "src/app",
                "src/presentation",
            )
        }
    }
}
