plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.ksp)
    alias(libs.plugins.hilt.android)
    // Turns app/google-services.json into the google_app_id / google_api_key / project_id resources
    // FirebaseApp.initializeApp() reads. Not optional for the ad stack: the base-application AAR calls
    // Firebase (AppCheck / Messaging / Firestore / RemoteConfig) unguarded in Application.onCreate, and
    // Remote Config is what resolves an AdsScript key into an AdMob unit id. A json whose
    // package_name does not match applicationId fails this plugin at configure time, by design.
    alias(libs.plugins.google.services)
    // Required, not optional: the AAR bundles firebase-crashlytics, whose init reads a build-ID
    // resource that only this plugin generates. Without it FirebaseInitProvider throws
    // "The Crashlytics build ID is missing" before Application.onCreate ever runs.
    alias(libs.plugins.firebase.crashlytics)
}

android {
    // Code namespace mirrors the sample app's package so R/BuildConfig and the custom view names in
    // the layouts (com.ronasoftstudios.earmaxfxpro.VisualizerView) resolve exactly as they do there.
    namespace = "com.ronasoftstudios.earmaxfxpro"
    compileSdk = 36

    defaultConfig {
        // Distinct applicationId so the clone installs ALONGSIDE the sample instead of replacing it —
        // the sample has to stay on the device to diff clone vs original screen by screen.
        applicationId = "microphone.speaker.volumebooster.soundamplifier"
        minSdk = 28
        targetSdk = 36
        versionCode = 100
        versionName = "1.0.0"
    }

    buildFeatures {
        buildConfig = true
        viewBinding = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
}

dependencies {
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.lifecycle.runtime.ktx)
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    // Backing for net/NetworkLogger — the curl/request/response tracing the brief requires of any
    // backend call. The app itself is fully local, so this is the spine, not live traffic.
    implementation(libs.okhttp)

    // Ads scaffold. `api`-exposes the base-application AAR (AdMob + AppsFlyer + Firebase + billing);
    // AdsScript keys, AdsManagerImpl and the banner/native layouts all come from here.
    //
    // The two manifest side effects this AAR brings are neutralised in src/main/AndroidManifest.xml:
    // its LAUNCHER splash and its ~20 PDF/Office <activity-alias> intent filters are `tools:node`
    // removed, so a mic amplifier stays one launcher entry and does not advertise itself as a PDF
    // reader. Expect the APK to grow (~110MB debug) — that is the AAR's mediation/analytics payload.
    // util/Logger.kt stays vendored: it is the trace spine and predates this dependency.
    implementation(project(":base-application-wrapper"))

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
}
