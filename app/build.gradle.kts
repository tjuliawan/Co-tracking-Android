import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.ksp)
}

// Kredensial keystore rilis dibaca dari local.properties (tidak di-commit)
// supaya password tidak pernah masuk ke git. Lihat docs/bookstack/14-rilis-apk-in-app-update.md.
val releaseKeystoreProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.example.coatracking"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.coatracking"
        minSdk = 23
        targetSdk = 36
        versionCode = 2
        versionName = "1.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Base URL backend Laravel untuk build DEBUG (dev/testing lokal) —
        // LAN IP/tunnel, boleh sering berubah. Build RELEASE (rilis ke driver)
        // selalu pakai domain produksi tetap, di-override di buildTypes.release
        // di bawah — supaya tidak ada risiko lupa ganti manual sebelum rilis.
        //
        // TESTING SEMENTARA (2026-08-06): diarahkan ke `php artisan serve`
        // lokal di 192.168.100.134:8585 untuk uji fitur check-in/out.
        // BALIKIN ke domain produksi setelah selesai testing.
        buildConfigField(
            "String",
            "API_BASE_URL",
            "\"http://192.168.100.134:8585/api/v1/driver-hub/\""
        )
    }

    buildFeatures {
        buildConfig = true
        viewBinding = true
    }

    signingConfigs {
        create("release") {
            val storeFilePath = releaseKeystoreProps.getProperty("RELEASE_STORE_FILE")
            if (!storeFilePath.isNullOrBlank()) {
                storeFile = file(storeFilePath)
                storePassword = releaseKeystoreProps.getProperty("RELEASE_STORE_PASSWORD")
                keyAlias = releaseKeystoreProps.getProperty("RELEASE_KEY_ALIAS")
                keyPassword = releaseKeystoreProps.getProperty("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // Kosongkan RELEASE_STORE_FILE di local.properties (mis. di mesin dev
            // yang belum setup keystore) → signingConfig ini otomatis tidak
            // terpasang dan build release jatuh ke unsigned, bukan error hard-fail.
            if (!releaseKeystoreProps.getProperty("RELEASE_STORE_FILE").isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("release")
            }
            // Domain produksi tetap — build release SELALU pakai ini, tidak
            // pernah LAN IP/tunnel dev, apapun isi API_BASE_URL di defaultConfig.
            buildConfigField(
                "String",
                "API_BASE_URL",
                "\"http://192.168.100.134:8585/api/v1/driver-hub/\""
            )
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.swiperefreshlayout)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.moshi)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging.interceptor)
    implementation(libs.moshi)
    implementation(libs.moshi.kotlin)
    implementation(libs.play.services.location)
    implementation(libs.play.services.code.scanner)
    implementation(libs.androidx.exifinterface)
    implementation(libs.osmdroid.android)

    // Room Database
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    // Encrypted SharedPreferences untuk token storage
    implementation(libs.security.crypto)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}