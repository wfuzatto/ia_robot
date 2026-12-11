plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
val releaseStoreFile = providers.environmentVariable("IA_ROBOT_RELEASE_STORE_FILE").orNull
val releaseStorePassword = providers.environmentVariable("IA_ROBOT_RELEASE_STORE_PASSWORD").orNull
val releaseKeyAlias = providers.environmentVariable("IA_ROBOT_RELEASE_KEY_ALIAS").orNull
val releaseKeyPassword = providers.environmentVariable("IA_ROBOT_RELEASE_KEY_PASSWORD").orNull
val hasStableReleaseKey = listOf(releaseStoreFile, releaseStorePassword, releaseKeyAlias, releaseKeyPassword)
    .all { !it.isNullOrBlank() }
android {
    namespace = "br.com.iarobot"
    compileSdk = 35
    ndkVersion = "27.2.12479018"
    defaultConfig {
        applicationId = "br.com.iarobot"
        minSdk = 28
        targetSdk = 35
        versionCode = 69
        versionName = "0.1.68"
        manifestPlaceholders["applicationLabel"] = "IA Robot"
        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild { cmake { arguments += listOf("-DANDROID_STL=c++_shared") } }
    }
    signingConfigs {
        if (hasStableReleaseKey) {
            create("stableRelease") {
                storeFile = file(releaseStoreFile!!)
                storePassword = releaseStorePassword!!
                keyAlias = releaseKeyAlias!!
                keyPassword = releaseKeyPassword!!
            }
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = if (hasStableReleaseKey) signingConfigs.getByName("stableRelease")
                else signingConfigs.getByName("debug") // Fallback keeps CI buildable; use the same private key for every installable update.
        }
        create("preview") {
            initWith(getByName("release"))
            applicationIdSuffix = ".preview"
            versionNameSuffix = "-preview"
            manifestPlaceholders["applicationLabel"] = "IA Robot · Teste"
            signingConfig = if (hasStableReleaseKey) signingConfigs.getByName("stableRelease")
                else signingConfigs.getByName("debug")
        }
        create("previewSafe") {
            initWith(getByName("release"))
            applicationIdSuffix = ".previewsafe"
            versionNameSuffix = "-preview-safe"
            manifestPlaceholders["applicationLabel"] = "IA Robot · Teste seguro"
            signingConfig = if (hasStableReleaseKey) signingConfigs.getByName("stableRelease")
                else signingConfigs.getByName("debug")
        }
        create("previewCurrent") {
            initWith(getByName("release"))
            applicationIdSuffix = ".previewcurrent"
            versionNameSuffix = "-preview-current"
            manifestPlaceholders["applicationLabel"] = "IA Robot · Correção atual"
            signingConfig = if (hasStableReleaseKey) signingConfigs.getByName("stableRelease")
                else signingConfigs.getByName("debug")
        }
        create("previewFaceReset") {
            initWith(getByName("release"))
            applicationIdSuffix = ".previewfacereset"
            versionNameSuffix = "-preview-companion"
            manifestPlaceholders["applicationLabel"] = "IA Robot · Face e voz"
            signingConfig = if (hasStableReleaseKey) signingConfigs.getByName("stableRelease")
                else signingConfigs.getByName("debug")
        }
        create("previewModes") {
            initWith(getByName("release"))
            applicationIdSuffix = ".previewmodes"
            versionNameSuffix = "-preview-modes"
            manifestPlaceholders["applicationLabel"] = "IA Robot · Modos"
            signingConfig = if (hasStableReleaseKey) signingConfigs.getByName("stableRelease")
                else signingConfigs.getByName("debug")
        }
        create("previewModesVoice") {
            initWith(getByName("release"))
            applicationIdSuffix = ".preview167"
            versionNameSuffix = "-preview-0.1.67"
            manifestPlaceholders["applicationLabel"] = "IA Robot · Preview 0.1.67"
            signingConfig = if (hasStableReleaseKey) signingConfigs.getByName("stableRelease")
                else signingConfigs.getByName("debug")
        }
        create("previewModesVoice168") {
            initWith(getByName("release"))
            applicationIdSuffix = ".preview168"
            versionNameSuffix = "-preview-0.1.68"
            manifestPlaceholders["applicationLabel"] = "IA Robot · Preview 0.1.68"
            signingConfig = if (hasStableReleaseKey) signingConfigs.getByName("stableRelease")
                else signingConfigs.getByName("debug")
        }
        create("previewVoiceReset") {
            initWith(getByName("release"))
            applicationIdSuffix = ".preview169"
            versionNameSuffix = "-voice-reset"
            manifestPlaceholders["applicationLabel"] = "IA Robot · Preview 0.1.69"
            signingConfig = if (hasStableReleaseKey) signingConfigs.getByName("stableRelease")
                else signingConfigs.getByName("debug")
        }
        create("previewSoftwareGain") {
            initWith(getByName("release"))
            applicationIdSuffix = ".preview171"
            versionNameSuffix = "-software-gain"
            manifestPlaceholders["applicationLabel"] = "IA Robot · Preview 0.1.71"
            signingConfig = if (hasStableReleaseKey) signingConfigs.getByName("stableRelease")
                else signingConfigs.getByName("debug")
        }
        create("previewVoiceGain") {
            initWith(getByName("release"))
            applicationIdSuffix = ".preview170"
            versionNameSuffix = "-voice-gain"
            manifestPlaceholders["applicationLabel"] = "IA Robot · Preview 0.1.70"
            signingConfig = if (hasStableReleaseKey) signingConfigs.getByName("stableRelease")
                else signingConfigs.getByName("debug")
        }
    }
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
androidComponents {
    onVariants(selector().all()) { variant ->
        if (variant.name == "previewVoiceReset") {
            variant.outputs.forEach { output ->
                output.versionCode.set(70)
                output.versionName.set("0.1.69-preview")
            }
        }
        if (variant.name == "previewSoftwareGain") {
            variant.outputs.forEach { output ->
                output.versionCode.set(72)
                output.versionName.set("0.1.71-preview")
            }
        }
        if (variant.name == "previewVoiceGain") {
            variant.outputs.forEach { output ->
                output.versionCode.set(71)
                output.versionName.set("0.1.70-preview")
            }
        }
    }
}
dependencies {
    implementation("androidx.activity:activity-ktx:1.10.1")
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("com.google.mlkit:face-detection:16.1.7")
    implementation("com.alphacephei:vosk-android:0.3.75")
    testImplementation("junit:junit:4.13.2")
}





