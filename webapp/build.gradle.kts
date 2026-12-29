plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Same build number and same upload key as the native app: build N+1 of either APK
// installs over build N of itself.
val buildNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1

val keyStorePath = System.getenv("KEYSTORE_PATH")
val keyStoreFile = if (keyStorePath != null) file(keyStorePath) else null
val useUploadKey = keyStoreFile != null && keyStoreFile.exists()

// The published web build lives in the repo as one gzipped tar (web-bundle.tar.gz,
// provenance in web-bundle.json) and is unpacked into the APK's assets at build time.
// No network is needed to build this APK or to run it.
val unpackWebBundle = tasks.register<Copy>("unpackWebBundle") {
    val bundle = file("web-bundle.tar.gz")
    doFirst {
        require(bundle.exists()) { "webapp/web-bundle.tar.gz is missing: the wrapper has no web build to ship" }
    }
    from(tarTree(resources.gzip(bundle)))
    into(layout.buildDirectory.dir("webassets/web"))
}

android {
    namespace = "com.tagaddod.fleet.web"
    compileSdk = 34

    defaultConfig {
        // Its own application id, so it installs next to the native app instead of over it.
        applicationId = "com.tagaddod.fleet.web"
        minSdk = 24
        targetSdk = 34
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
    }

    signingConfigs {
        if (useUploadKey) {
            create("upload") {
                storeFile = keyStoreFile
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS") ?: "fleet"
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            if (useUploadKey) signingConfig = signingConfigs.getByName("upload")
        }
        release {
            isMinifyEnabled = false
            if (useUploadKey) signingConfig = signingConfigs.getByName("upload")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("webassets"))

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

// The unpacked assets must exist before the merge step copies them into the APK.
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("Assets") }.configureEach {
    dependsOn(unpackWebBundle)
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-ktx:1.9.0")
    implementation("androidx.webkit:webkit:1.11.0")
}
