import org.jetbrains.kotlin.gradle.dsl.JvmTarget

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
	// (~/.android, where Gradle would auto-generate one, is wiped).
	// .tools/ is gitignored, so a fresh clone generates the (throwaway)
	// debug keystore before the debug build signs with it.
	val generateDebugKeystore = tasks.register<Exec>("generateDebugKeystore") {
		val storeFile = rootProject.file(".tools/debug.keystore")
		onlyIf { !storeFile.exists() }
		doFirst { storeFile.parentFile.mkdirs() }
		commandLine(
			// keytool is not always on PATH; use the JDK Gradle runs on.
			File(System.getProperty("java.home"), "bin/keytool"),
			"-genkeypair",
			"-keystore", storeFile.path,
			"-storepass", "android",
			"-alias", "androiddebugkey",
			"-keypass", "android",
			"-keyalg", "RSA", "-keysize", "2048",
			"-validity", "10000",
			"-dname", "CN=Android Debug,O=Android,C=US",
		)
	}
	// AGP creates the variant tasks after this block runs, so wire it lazily.
	tasks.matching { it.name == "preDebugBuild" }.configureEach {
		dependsOn(generateDebugKeystore)
	}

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
	kotlin {
		compilerOptions {
			jvmTarget.set(JvmTarget.JVM_17)
		}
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

	testImplementation("junit:junit:4.13.2")
	// Real org.json implementation; the Android stub in unit tests throws
	// "not mocked".
	testImplementation("org.json:json:20240303")
	// JVM implementation of the XmlPullParser API (Android ships KXML2 in the
	// platform); needed for the PropfindParser unit tests.
	testImplementation("net.sf.kxml:kxml2:2.3.0")
}
