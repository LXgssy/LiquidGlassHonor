import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.themekit.honorglass"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        minSdk = 33
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    compileOnly(platform("androidx.compose:compose-bom:2026.06.01"))
    compileOnly("androidx.compose.foundation:foundation")
    compileOnly("androidx.compose.ui:ui")
    compileOnly("androidx.compose.ui:ui-graphics")
    compileOnly("androidx.compose.material3:material3:1.5.0-alpha24")
    compileOnly("top.yukonga.miuix.kmp:miuix-ui:0.9.5-rc06")
    compileOnly("top.yukonga.miuix.kmp:miuix-blur:0.9.5-rc06")
    compileOnly("top.yukonga.miuix.kmp:miuix-material:0.9.5-rc06")
    compileOnly("androidx.compose.material:material-icons-core:1.7.8")
    compileOnly("androidx.dynamicanimation:dynamicanimation:1.0.0")
    compileOnly("androidx.activity:activity-compose:1.13.0")
}

afterEvaluate {
    tasks.matching { it.name.startsWith("extract") && it.name.endsWith("Annotations") }.configureEach { enabled = false }
    val stubTypedefs = layout.buildDirectory.file("intermediates/annotations_typedef_file/release/extractReleaseAnnotations/typedefs.txt")
    val stubAnnotations = tasks.register("stubHonorReleaseAnnotations") {
        outputs.file(stubTypedefs)
        doLast {
            val f = stubTypedefs.get().asFile
            f.parentFile.mkdirs()
            f.writeText("")
        }
    }
    tasks.matching { it.name == "syncReleaseLibJars" }.configureEach { dependsOn(stubAnnotations) }
}