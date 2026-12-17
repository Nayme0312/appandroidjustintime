import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    // Lee app/google-services.json y genera los recursos de Firebase (google_app_id, etc.).
    alias(libs.plugins.google.services)
    // Crashlytics: sube el mapping.txt de R8 en release para ver los errores sin ofuscar.
    alias(libs.plugins.firebase.crashlytics)
}

// Credenciales de firma desde local.properties (no se sube a git).
// Firebase Analytics en el APK debug: apagado salvo con -PanalyticsDebug=true (para DebugView).
// En release siempre activo. No afecta a Crashlytics.
val analyticsEnDebug = providers.gradleProperty("analyticsDebug").orNull == "true"

val propiedadesLocales = Properties().apply {
    val archivo = rootProject.file("local.properties")
    if (archivo.exists()) archivo.inputStream().use { load(it) }
}
val firmaStoreFile: String? = propiedadesLocales.getProperty("storeFile")
val firmaDisponible = firmaStoreFile != null &&
    listOf("storePassword", "keyAlias", "keyPassword").all { propiedadesLocales.getProperty(it) != null }

// Supabase (asistente Gemini): URL del proyecto y clave publishable desde local.properties
// (supabaseUrl y supabasePublishableKey), nunca escritas en el código. Si faltan quedan vacías
// y el asistente no podrá conectarse. La clave publishable solo identifica a la app: la
// protección real de la Edge Function no puede depender de que esta clave sea secreta.
val supabaseUrl: String = propiedadesLocales.getProperty("supabaseUrl").orEmpty().trim().trimEnd('/')
val supabasePublishableKey: String = propiedadesLocales.getProperty("supabasePublishableKey").orEmpty().trim()
if (supabaseUrl.isEmpty() || supabasePublishableKey.isEmpty()) {
    logger.warn("local.properties: falta supabaseUrl o supabasePublishableKey; el asistente no podrá conectarse.")
}

// Firebase (Remote Config: actualización obligatoria). Se leen los datos de
// app/google-services.json y se pasan a BuildConfig. Desde Crashlytics también se aplica el
// plugin google-services (recursos google_app_id, etc.): Firebase arranca desde esos recursos
// en AppUnsuspiro y VersionObligatoria reutiliza esa app. Estos campos quedan como respaldo.
val idAplicacion = "com.justintime.medapp"
@Suppress("UNCHECKED_CAST") // El JSON se lee como mapas genéricos: los tipos son conocidos.
val firebase: Map<String, String> = run {
    val archivo = file("google-services.json")
    if (!archivo.exists()) return@run emptyMap()
    val json = groovy.json.JsonSlurper().parse(archivo) as Map<String, Any?>
    val proyecto = json["project_info"] as Map<String, Any?>
    val cliente = (json["client"] as List<Map<String, Any?>>).firstOrNull {
        val info = it["client_info"] as Map<String, Any?>
        (info["android_client_info"] as Map<String, Any?>)["package_name"] == idAplicacion
    } ?: return@run emptyMap()
    mapOf(
        "APP_ID" to ((cliente["client_info"] as Map<String, Any?>)["mobilesdk_app_id"] as String),
        "API_KEY" to (((cliente["api_key"] as List<Map<String, Any?>>).first())["current_key"] as String),
        "PROJECT_ID" to (proyecto["project_id"] as String),
        "SENDER_ID" to (proyecto["project_number"] as String)
    )
}

android {
    namespace = "com.example.unsuspiro"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = idAplicacion
        minSdk = 24
        targetSdk = 37
        // Subir en cada versión que se publique. La actualización obligatoria compara este
        // número con min_required_version_code de Firebase Remote Config.
        versionCode = 15
        versionName = "1.0.10"

        // Bucle for (no forEach): así buildConfigField se llama sobre defaultConfig sin una
        // lambda de por medio y el IDE no lo marca como "Suspicious receiver type".
        for (clave in listOf("APP_ID", "API_KEY", "PROJECT_ID", "SENDER_ID")) {
            buildConfigField("String", "FIREBASE_$clave", "\"${firebase[clave].orEmpty()}\"")
        }
        // Supabase (ver supabaseUrl arriba).
        buildConfigField("String", "SUPABASE_URL", "\"$supabaseUrl\"")
        buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"$supabasePublishableKey\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // firebase_analytics_collection_enabled del manifiesto (ver analyticsEnDebug arriba).
        manifestPlaceholders["analyticsActivo"] = "true"
    }

    signingConfigs {
        create("release") {
            if (firmaDisponible) {
                storeFile = rootProject.file(firmaStoreFile!!)
                storePassword = propiedadesLocales.getProperty("storePassword")
                keyAlias = propiedadesLocales.getProperty("keyAlias")
                keyPassword = propiedadesLocales.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // Sin las 4 credenciales en local.properties el bundle sale sin firmar.
            if (firmaDisponible) {
                signingConfig = signingConfigs.getByName("release")
            }
            // AGP 9.3+: equivale a isMinifyEnabled = true + isShrinkResources = true (R8 reduce,
            // ofusca y optimiza el código de TODA la app y quita los recursos sin usar).
            // Reglas propias en src/main/keepRules/*.keep.
            optimization {
                enable = true
            }
            // Crashlytics: sube el mapping.txt de R8 al compilar release (tarea
            // uploadCrashlyticsMappingFileRelease). La app no tiene código nativo propio (NDK).
            configure<com.google.firebase.crashlytics.buildtools.gradle.CrashlyticsExtension> {
                mappingFileUploadEnabled = true
            }
        }
        debug {
            // Analytics apagado en pruebas salvo -PanalyticsDebug=true: no mezcla datos con producción.
            manifestPlaceholders["analyticsActivo"] = analyticsEnDebug.toString()
            // Debug no se minifica: no hay mapping que subir.
            configure<com.google.firebase.crashlytics.buildtools.gradle.CrashlyticsExtension> {
                mappingFileUploadEnabled = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        // BuildConfig.DEBUG: el modo pruebas (sin paywall) solo en el APK debug.
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    // Reloj del Dashboard consciente del ciclo de vida (ya venía como dependencia transitiva)
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.compose.material:material-icons-extended")
    // Autenticación con Google
    implementation("com.google.android.gms:play-services-auth:21.0.0")
    // Guardar preferencia de sesión iniciada (DataStore)
    // Firebase (BoM 34) ya obligaba a usar la 1.1.3 en vez de la 1.0.0 que se declaraba aquí.
    // Se fija explícita para que el cambio quede a la vista y no vuelva a pasar en silencio.
    implementation("androidx.datastore:datastore-preferences:1.1.3")
    implementation("androidx.compose.animation:animation")
    // Pasarela de Pagos Oficial de Google Play (versión Kotlin con corrutinas).
    // Billing 8: enablePendingPurchases(PendingPurchasesParams), enableAutoServiceReconnection()
    // y queryProductDetailsAsync con QueryProductDetailsResult.
    implementation("com.android.billingclient:billing-ktx:8.3.0")
    // Reseña dentro de la app (Google Play In-App Review). Ver InAppReviewHelper.
    implementation("com.google.android.play:review-ktx:2.0.2")
    // Firebase: Remote Config (actualización obligatoria), Crashlytics (fallos) y Analytics
    // (Crashlytics lo usa para registrar lo que pasó antes de cada fallo).
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.config)
    implementation(libs.firebase.crashlytics)
    implementation(libs.firebase.analytics)
    // Acceso con correo + contraseña (Firebase Authentication, proveedor Email/Password).
    implementation("com.google.firebase:firebase-auth")
    // Prueba gratuita de 24 h por cuenta: documento usuarios/{uid} con la hora del servidor
    // (ver PruebaGratis). Sin versión propia: la fija el mismo Firebase BoM de arriba.
    implementation("com.google.firebase:firebase-firestore")
    testImplementation(libs.junit)
    // org.json real para las pruebas locales (el de android.jar es un stub vacío).
    testImplementation("org.json:json:20240303")
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}