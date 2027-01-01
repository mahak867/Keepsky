import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

fun prop(name: String): String = providers.gradleProperty(name).orNull.orEmpty()

android {
    namespace = "app.keepsky"
    compileSdk = 36

    defaultConfig {
        applicationId = prop("keepsky.applicationId")
        minSdk = 26
        targetSdk = 36
        versionCode = prop("keepsky.versionCode").toInt()
        versionName = prop("keepsky.versionName")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "SERVER_URL", "\"${prop("keepsky.serverUrl")}\"")
        buildConfigField("String", "SKY_URL", "\"${prop("keepsky.skyUrl")}\"")
        buildConfigField("String", "PRODUCT_MONTHLY", "\"${prop("keepsky.productMonthly")}\"")
        buildConfigField("String", "PRODUCT_YEARLY", "\"${prop("keepsky.productYearly")}\"")
    }

    signingConfigs {
        // Test builds only: a well-known password and no rights on Google Play. Sharing it lets a newer test build
        // install over an older one, whoever built it.
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        // The Play upload key stays with the owner (see RELEASE.md). Nothing about it is in the repository.
        val upload = System.getenv("KEEPSKY_UPLOAD_STORE")
        if (!upload.isNullOrBlank()) {
            create("upload") {
                storeFile = file(upload)
                storePassword = System.getenv("KEEPSKY_UPLOAD_STORE_PASSWORD")
                keyAlias = System.getenv("KEEPSKY_UPLOAD_KEY_ALIAS")
                keyPassword = System.getenv("KEEPSKY_UPLOAD_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("upload")
        }
        // For friends who try it: the released app in everything but the name, downloaded from a web page, and able to
        // bring itself up to date (src/friends). It leaves here unsigned; tools/friends_key.py has the rest.
        create("friends") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
            applicationIdSuffix = ".test"
            versionNameSuffix = " (${prop("keepsky.versionCode")})"
            signingConfig = null
            val from = prop("keepsky.updateUrl")
            buildConfigField("String", "UPDATE_URL", "\"$from\"")
            // Only the proof on the emulator asks a plain http address, on the same computer.
            manifestPlaceholders["cleartext"] = from.startsWith("http://10.0.2.2:").toString()
        }
    }

    sourceSets {
        for (name in listOf("debug", "release")) getByName(name).kotlin.srcDir("src/noupdates/kotlin")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // The words are in the app's own tables, not in Android's resources, so Google Play can't deliver them one language
    // at a time. All of them come along, and a language picked later in the phone's settings is there at once.
    bundle { language { enableSplit = false } }

    lint {
        warningsAsErrors = false
        abortOnError = true
        // Newer library versions are a choice to make on purpose, not a build failure.
        disable += setOf("OldTargetApi", "UseKtx", "GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
        textReport = true
    }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/INDEX.LIST", "META-INF/DEPENDENCIES")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.coroutines.android)
    implementation(libs.work.runtime)
    implementation(libs.billing)
    implementation(libs.coil.compose)
    implementation(libs.exif)
    implementation(libs.splash)
    constraints {
        // Play Billing's own libraries ask for a Fragment too old for the photo picker and the alerts prompt.
        implementation(libs.fragment)
    }

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.test.junit)
    debugImplementation(libs.compose.ui.test.manifest)
}
