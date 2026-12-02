plugins {
	id("com.android.application")
	id("org.jetbrains.kotlin.android")
	id("org.jetbrains.kotlin.plugin.compose")
}

android {
	namespace = "com.julianlam.calscribe"
	compileSdk = 36

	defaultConfig {
		applicationId = "com.julianlam.calscribe"
		minSdk = 36
		targetSdk = 36
		versionCode = 1
		versionName = "1.0.0"
	}

	// Debug keystore kept in .tools/ so it survives container resets
	// (~/.android, where Gradle would auto-generate one, is wiped)
	signingConfigs {
		create("projectDebug") {
			storeFile = rootProject.file(".tools/debug.keystore")
			storePassword = "android"
			keyAlias = "androiddebugkey"
			keyPassword = "android"
		}
	}

	buildTypes {
		debug {
			signingConfig = signingConfigs.getByName("projectDebug")
		}
		release {
			isMinifyEnabled = false
		}
	}
	compileOptions {
		sourceCompatibility = JavaVersion.VERSION_17
		targetCompatibility = JavaVersion.VERSION_17
	}
	kotlinOptions {
		jvmTarget = "17"
	}
	buildFeatures {
		compose = true
	}
}

dependencies {
	val composeBom = platform("androidx.compose:compose-bom:2025.05.01")
	implementation(composeBom)
	implementation("androidx.compose.ui:ui")
	implementation("androidx.compose.ui:ui-tooling-preview")
	implementation("androidx.compose.material3:material3")
	implementation("androidx.compose.material:material-icons-extended")
	implementation("androidx.activity:activity-compose:1.10.1")
	implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
	implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
	implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
	implementation("com.squareup.okhttp3:okhttp:4.12.0")
	debugImplementation("androidx.compose.ui:ui-tooling")
}
