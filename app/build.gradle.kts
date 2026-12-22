import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Release-Schlüssel liegt bewusst außerhalb des Repositories (nicht einchecken!).
val signingProps = Properties().apply {
    val f = File(System.getProperty("user.home"), ".android/refunkzero-release.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "app.funkscan"
    compileSdk = 34

    defaultConfig {
        applicationId = "app.funkscan"
        minSdk = 23
        targetSdk = 34
        versionCode = 6
        versionName = "0.0.6"
    }

    signingConfigs {
        if (signingProps.containsKey("storeFile")) {
            create("release") {
                storeFile = file(signingProps.getProperty("storeFile"))
                storePassword = signingProps.getProperty("storePassword")
                keyAlias = signingProps.getProperty("keyAlias")
                keyPassword = signingProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    lint {
        abortOnError = false
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
