// AGP 9 trae Kotlin integrado: no hace falta aplicar org.jetbrains.kotlin.android.
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
    alias(libs.plugins.ktlint)
}

// Firma de release (APK para el segundo usuario): `keystore.properties` en la raíz, fuera de Git, con
// storeFile, storePassword, keyAlias y keyPassword. Sin él, `assembleRelease` sale sin firmar.
val releaseSigning = rootProject.file("keystore.properties").takeIf { it.exists() }?.let { file ->
    Properties().apply { file.inputStream().use(::load) }
}

// Proyecto de Supabase (D-044): `supabase.properties` en la raíz con `url` y `publishableKey`. Ambos
// son públicos por diseño (la seguridad la pone RLS). Sin él, la app funciona sin cuentas.
val supabase = rootProject.file("supabase.properties").takeIf { it.exists() }?.let { file ->
    Properties().apply { file.inputStream().use(::load) }
}

android {
    namespace = "com.isiteki.app"
    // API 37 (Android 17), versión menor 37.2: Compose 1.13 exige al menos 37.1.
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.isiteki.app"
        minSdk = 26
        targetSdk = 37
        // Cada APK que se reparte sube versionCode: Android no instala encima una versión igual o menor.
        versionCode = 10
        versionName = "0.10.0"

        // Tests instrumentados (ARCHITECTURE.md §7.3): `connectedDebugAndroidTest` con el móvil conectado.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "SUPABASE_URL", "\"${supabase?.getProperty("url").orEmpty()}\"")
        buildConfigField("String", "SUPABASE_KEY", "\"${supabase?.getProperty("publishableKey").orEmpty()}\"")
    }

    signingConfigs {
        releaseSigning?.let { props ->
            create("release") {
                storeFile = file(props.getProperty("storeFile"))
                storePassword = props.getProperty("storePassword")
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

// ktlint: `ktlintCheck` va dentro de `check`; `ktlintFormat` corrige. Reglas en .editorconfig.
ktlint {
    version.set(libs.versions.ktlint.get())
    android.set(true)
}

// El plugin de Room también copia `schemas/` a los assets de androidTest (MigrationTest los lee).
room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.datetime)
    // Alinea kotlinx-serialization (llega por dependencias transitivas en 1.7.3) con la 1.8.1 que
    // exige room-testing: los tests instrumentados heredan las versiones de la app y, con 1.7.3,
    // MigrationTest falla al leer los esquemas con AbstractMethodError.
    implementation(platform(libs.kotlinx.serialization.bom))

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.truth)

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.truth)
}
