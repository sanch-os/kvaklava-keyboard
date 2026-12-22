// The smallest app that gives KvaKlava a button. See docs/widgets/FOR-APP-DEVELOPERS.md
plugins {
    id("com.android.application")
}

android {
    namespace = "app.kvaklava.sample.notes"
    compileSdk = 37

    defaultConfig {
        applicationId = "app.kvaklava.sample.notes"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
