plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt.android)
}

fun releaseValue(envName: String, propName: String): String? =
    providers.environmentVariable(envName).orNull?.takeIf { it.isNotBlank() }
        ?: providers.gradleProperty(propName).orNull?.takeIf { it.isNotBlank() }

val releaseKeystorePath = releaseValue("DEUTSCHPATH_KEYSTORE_PATH", "deutschpath.keystorePath")
val releaseKeystorePassword = releaseValue("DEUTSCHPATH_KEYSTORE_PASSWORD", "deutschpath.keystorePassword")
val releaseKeyAlias = releaseValue("DEUTSCHPATH_KEY_ALIAS", "deutschpath.keyAlias")
val releaseKeyPassword = releaseValue("DEUTSCHPATH_KEY_PASSWORD", "deutschpath.keyPassword")
val hasReleaseSigning = releaseKeystorePath != null
if (hasReleaseSigning && (
        releaseKeystorePassword == null ||
            releaseKeyAlias == null ||
            releaseKeyPassword == null
        )
) {
    error(
        "DEUTSCHPATH_KEYSTORE_PATH / deutschpath.keystorePath is set but one or more signing credentials " +
            "(DEUTSCHPATH_KEYSTORE_PASSWORD / deutschpath.keystorePassword, " +
            "DEUTSCHPATH_KEY_ALIAS / deutschpath.keyAlias, " +
            "DEUTSCHPATH_KEY_PASSWORD / deutschpath.keyPassword) are missing.",
    )
}

android {
    namespace = "com.deutschpath.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.deutschpath.app"
        minSdk = 26
        targetSdk = 37
        versionCode = releaseValue("DEUTSCHPATH_VERSION_CODE", "deutschpath.versionCode")?.toInt() ?: 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(releaseKeystorePath!!)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    bundle {
        abi { enableSplit = true }
        density { enableSplit = true }
        language { enableSplit = false }
    }

    lint {
        checkReleaseBuilds = true
        abortOnError = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "META-INF/services/io.grpc.*"
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                // Real graphics: the simulated ones have no path maths, so a tap inside a shape with unequal corners is lost.
                it.systemProperty("robolectric.graphicsMode", "NATIVE")
                it.systemProperty(
                    "robolectric.dependency.repo.url",
                    "https://maven-central.storage-download.googleapis.com/maven2",
                )
                it.systemProperty(
                    "robolectric.dependency.repo.id",
                    "google-maven-central-mirror",
                )
            }
        }
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:domain"))
    implementation(project(":core:data"))
    implementation(project(":core:speech"))
    implementation(project(":core:ai"))
    implementation(project(":core:ui"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3.adaptive.navigation.suite)
    implementation(libs.androidx.compose.material3.adaptive)

    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui.compose)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.room.runtime)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.room.runtime)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}
