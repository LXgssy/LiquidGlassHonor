plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.github.liuran001.mmliquidglass"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.lxgssy.liquidglasshonor"
        minSdk = 33
        targetSdk = 34
        versionCode = providers.gradleProperty("releaseCode").map { it.toInt() }.orElse(28).get()
        versionName = providers.gradleProperty("releaseVersion").orElse("1.0.27").get()
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "META-INF/versions/**",
        )
    }
}

dependencies {
    implementation("io.github.kyant0:backdrop:2.0.2")
    implementation("io.github.kyant0:shapes:1.2.1")
    implementation(platform("androidx.compose:compose-bom:2026.06.01"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3:1.5.0-alpha24")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.dynamicanimation:dynamicanimation:1.0.0")
    implementation("androidx.graphics:graphics-shapes:1.1.0")
    implementation("androidx.compose.animation:animation")
    implementation(project(":honor-glass-local"))
    implementation("top.yukonga.miuix.kmp:miuix-ui-android:0.9.3")
    implementation("top.yukonga.miuix.kmp:miuix-blur-android:0.9.3")
    implementation("top.yukonga.miuix.kmp:miuix-icons-android:0.9.3")
    implementation("androidx.compose.material:material-icons-core:1.7.8")
    constraints {
        implementation("androidx.core:core:1.19.1")
        implementation("androidx.core:core-ktx:1.19.1")
        implementation("androidx.navigationevent:navigationevent:1.1.2")
    }
    compileOnly("io.github.libxposed:api:102.0.0")
    implementation("io.github.libxposed:service:102.0.0")
}

configurations.all {
    resolutionStrategy {
        force("org.jetbrains.kotlin:kotlin-stdlib:2.4.21")
        force("org.jetbrains.kotlin:kotlin-stdlib-common:2.4.21")
    }
}



























