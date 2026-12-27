import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Keystore dedicato, facoltativo (fuori da git). Con la chiave, stessa firma per debug e release:
// ogni APK nuovo si installa SOPRA il precedente, senza disinstallare.
// Senza `.signing/keystore.properties` il debug usa la chiave di debug di Android e il release esce non firmato.
val signingFile = rootProject.file(".signing/keystore.properties")
val signingProps: Properties? = if (signingFile.exists()) Properties().apply { signingFile.inputStream().use { load(it) } } else null

android {
    namespace = "com.the151universe.art"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.the151universe.art"
        minSdk = 26
        targetSdk = 36
        versionCode = 92
        versionName = "0.74.1"
    }

    signingConfigs {
        if (signingProps != null) create("art") {
            storeFile = rootProject.file(".signing/" + signingProps.getProperty("storeFile"))
            storePassword = signingProps.getProperty("storePassword")
            keyAlias = signingProps.getProperty("keyAlias")
            keyPassword = signingProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        debug {
            if (signingProps != null) signingConfig = signingConfigs.getByName("art")
        }
        release {
            if (signingProps != null) signingConfig = signingConfigs.getByName("art")
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        // META-INF/versions/9/OSGI-INF/MANIFEST.MF: c'è in jsch (#ta01) e in jspecify, all'app non serve
        resources.excludes += listOf("META-INF/*.version", "DebugProbesKt.bin", "META-INF/versions/9/OSGI-INF/MANIFEST.MF")
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    implementation("com.google.android.material:material:1.13.0")
    // la Box per SFTP (#ta01): la stessa libreria di 151 Health, 151 Storage e 151 Entertainment
    implementation("com.github.mwiede:jsch:0.2.21")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20231013")   // org.json vero nelle prove (quello di Android è uno stub)
}
