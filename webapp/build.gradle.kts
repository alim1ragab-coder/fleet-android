import java.io.File
import java.net.URI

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

// The published web build is fetched from the live site at build time and packed into
// the APK's assets, so the app ships the running site exactly as published and needs no
// network to start. web-assets.txt pins every file: <url> <path inside assets/web>.
val webAssetsList = file("web-assets.txt")

val downloadWebAssets = tasks.register("downloadWebAssets") {
    val outDir = layout.buildDirectory.dir("webassets/web")
    inputs.file(webAssetsList)
    outputs.dir(outDir)
    doLast {
        require(webAssetsList.exists()) { "webapp/web-assets.txt is missing: the wrapper has no web build to ship" }
        val root = outDir.get().asFile
        root.deleteRecursively()
        root.mkdirs()
        var fetched = 0
        webAssetsList.readLines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .forEach { line ->
                val parts = line.split(Regex("\\s+"), 2)
                val uri = URI(parts[0])
                val target = File(root, if (parts.size > 1) parts[1] else uri.path.trimStart('/'))
                target.parentFile.mkdirs()
                uri.toURL().openStream().use { input -> target.outputStream().use { output -> input.copyTo(output) } }
                fetched++
            }
        require(fetched > 0) { "webapp/web-assets.txt lists no files" }
        logger.lifecycle("webapp: fetched $fetched web files from the live site")
    }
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

// The assets must be on disk before the merge step copies them into the APK.
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("Assets") }.configureEach {
    dependsOn(downloadWebAssets)
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-ktx:1.9.0")
    implementation("androidx.webkit:webkit:1.11.0")
}
