plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.yohuadan.bj40launcher"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.yohuadan.bj40launcher"
        minSdk = 28
        targetSdk = 35
        versionCode = 5
        versionName = "1.9.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = true
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}
