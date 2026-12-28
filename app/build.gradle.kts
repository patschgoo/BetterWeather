plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "app.betterweather"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.betterweather"
        minSdk = 26
        targetSdk = 36
        // Every CI build gets the next number (the run number); people see it as the last part of the version,
        // e.g. "1.0.115". Local builds are 1.0.1.
        val build = providers.gradleProperty("betterweather.versionCode").get().toInt()
        versionCode = build
        versionName = providers.gradleProperty("betterweather.versionName").get() + "." + build
    }

    // One fixed key for every build, so an update installs over the previous one. CI writes the keystore from
    // repository secrets; without them (local builds) the usual debug key is used.
    val keystore = rootProject.file("signing.jks")
    signingConfigs {
        if (keystore.exists()) create("shared") {
            storeFile = keystore
            storePassword = System.getenv("SIGNING_PASSWORD")
            keyAlias = "betterweather"
            keyPassword = System.getenv("SIGNING_PASSWORD")
        }
    }

    buildTypes {
        debug {
            signingConfigs.findByName("shared")?.let { signingConfig = it }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
    dependenciesInfo {
        // No Google-encrypted dependency blob in the APK.
        includeInApk = false
        includeInBundle = false
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":core:data"))
    implementation(project(":core:consensus"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.compose.material.icons.core)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.hilt.android)
    implementation(libs.glance.appwidget)
    implementation(libs.maplibre.android)
    implementation(libs.work.runtime.ktx)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.glance.appwidget.testing)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.work.testing)
    debugImplementation(libs.compose.ui.test.manifest)
}

// Robolectric's Android jar, fetched by Gradle (cached between CI runs) instead of by Robolectric itself, whose own
// download from Maven Central is not cached and gets "429 Too Many Requests" on busy CI runners.
// One configuration per jar: in a single one Gradle would keep only the newest version of the module.
val robolectricAndroid = listOf(
    "15-robolectric-13954326-i7", // tests with @Config(sdk = [35])
    "16-robolectric-13921718-i7", // tests on the default SDK (targetSdk 36), as Robolectric 4.16 names it
).mapIndexed { i, version ->
    configurations.create("robolectricAndroid$i") { isTransitive = false }.also {
        dependencies.add(it.name, "org.robolectric:android-all-instrumented:$version")
    }
}
val robolectricJars = tasks.register<Sync>("robolectricJars") {
    from(robolectricAndroid)
    into(layout.buildDirectory.dir("robolectric-jars"))
}

tasks.withType<Test>().configureEach {
    dependsOn(robolectricJars)
    systemProperty("robolectric.offline", "true")
    systemProperty("robolectric.dependency.dir", layout.buildDirectory.dir("robolectric-jars").get().asFile.absolutePath)
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

// Unit tests run against the debug variant only; release adds nothing they could catch.
androidComponents {
    beforeVariants(selector().withBuildType("release")) { it.hostTests.forEach { (_, t) -> t.enable = false } }
}
