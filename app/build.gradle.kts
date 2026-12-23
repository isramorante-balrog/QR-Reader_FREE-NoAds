import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// La firma se lee de keystore.properties (local) o de variables de entorno (CI).
// Sin ninguna de las dos, el release se compila sin firmar.
val signing = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use(::load)
}
fun secret(name: String): String? = signing.getProperty(name) ?: System.getenv(name)?.ifEmpty { null }

android {
    namespace = "io.github.isramorantebalrog.qrreader"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.isramorantebalrog.qrreader"
        minSdk = 24
        targetSdk = 36
        versionCode = 2
        versionName = "1.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    androidResources {
        localeFilters += listOf("en", "es")
    }

    signingConfigs {
        if (secret("QR_KEYSTORE_FILE") != null) {
            create("release") {
                storeFile = file(secret("QR_KEYSTORE_FILE")!!)
                storePassword = secret("QR_KEYSTORE_PASSWORD")
                keyAlias = secret("QR_KEY_ALIAS")
                keyPassword = secret("QR_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Google cifra este bloque con su llave; fuera, para que el APK sea auditable.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    lint {
        warningsAsErrors = false
        abortOnError = true
        disable += listOf("GradleDependency", "AndroidGradlePluginVersion", "NewerVersionAvailable")
    }
}

dependencies {
    implementation(libs.activity)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.zxingcpp)

    testImplementation(libs.junit)
    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.test.ext)
    androidTestImplementation(libs.uiautomator)
}
