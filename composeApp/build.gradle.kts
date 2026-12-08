import java.util.Properties
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.XCFramework

plugins {
    kotlin("multiplatform")
    kotlin("plugin.serialization")
    kotlin("plugin.compose")
    id("org.jetbrains.compose")
    id("com.android.library")
}

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    val xcf = XCFramework("composeApp")
    listOf(iosArm64(), iosSimulatorArm64()).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "composeApp"
            isStatic = false
            linkerOpts("-lsqlite3")
            xcf.add(this)
        }
    }

    sourceSets {
        // composeApp had no test source set at all. Added for the pure logic
        // that ships strings straight to the screen — a filter summary built
        // from two kinds of pick is invisible to every compiler check and
        // immediately visible to everyone else when it is wrong.
        val commonTest by getting {
            dependencies {
                implementation(kotlin("test"))
            }
        }

        val commonMain by getting {
            dependencies {
                implementation(project(":core"))
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.material3)
                implementation(compose.materialIconsExtended)
                implementation(compose.ui)
                implementation(compose.components.resources)
                // System back for overlays and multi-step flows (in-app browser,
                // add-station steps). Already in the build at runtime through
                // navigation-compose; declared so common code can call it.
                // Keep in step with the org.jetbrains.compose plugin version.
                implementation("org.jetbrains.compose.ui:ui-backhandler:1.8.0")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
                implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
                implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.6.0")
                // Multiplatform navigation
                implementation("org.jetbrains.androidx.navigation:navigation-compose:2.9.0-beta01")
                // Multiplatform lifecycle viewmodel
                implementation("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0-beta01")
                implementation("org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose:2.9.0-beta01")
                implementation("io.coil-kt.coil3:coil-compose:3.0.4")
            }
        }

        val androidMain by getting {
            dependencies {
                implementation("androidx.activity:activity-compose:1.8.1")
                implementation("com.google.firebase:firebase-auth-ktx:22.1.1")
                implementation("com.google.android.gms:play-services-auth:20.7.0")
                // Nearby-station search. `:android:app` already ships this (at
                // 21.0.1); :composeApp needs its own edge because the dependency
                // runs app → library, so the app's classpath is not this one's.
                implementation("com.google.android.gms:play-services-location:21.0.1")
                implementation("io.coil-kt.coil3:coil-network-okhttp:3.0.4")
                // Play In-App Updates — AV2-7.1 task (b). Android's answer to
                // the one thing iOS cannot do here: an update taken without
                // leaving the app. iOS links out to the App Store because it has
                // no other option, and copying that would be porting a
                // constraint (see README rule 3).
                //
                // Here rather than in `:android:app` because the surfaces that
                // use it are shared composables and the expect/actual seam has
                // to resolve inside this module.
                implementation("com.google.android.play:app-update-ktx:2.1.0")
                // Play Billing for the support tiers (ui/support/PlayBilling.kt).
                implementation("com.android.billingclient:billing-ktx:9.1.0")
                // Play In-App Review: the store's own rating card
                // (ui/review/StoreReview.android.kt).
                implementation("com.google.android.play:review:2.0.2")
            }
        }

        // The Android actuals are mostly Android APIs, which a JVM unit test
        // cannot exercise. What it CAN exercise is the handful of decisions
        // inside them that are not Android at all: a filename that has to match
        // the shipped app's byte for byte, and a haptic mapping that is pure
        // taste. Both are invisible to every compiler check and both have a
        // second implementation in `android/` that they must not drift from.
        val androidUnitTest by getting {
            dependencies {
                implementation(kotlin("test"))
            }
        }

        val iosMain by creating {
            dependsOn(commonMain)
            dependencies {
                implementation("io.coil-kt.coil3:coil-network-ktor3:3.0.4")
            }
        }

        val iosArm64Main by getting { dependsOn(iosMain) }
        val iosSimulatorArm64Main by getting { dependsOn(iosMain) }
    }
}

android {
    namespace = "com.stationly.composeapp"
    compileSdk = 36
    defaultConfig {
        minSdk = 26
        targetSdk = 36
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "com.stationly.app.resources"
    generateResClass = auto
}
