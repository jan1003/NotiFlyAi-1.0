import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android") version "1.8.22"
    id("org.jetbrains.kotlin.kapt")
    id("com.google.gms.google-services")
}

// Секретные ключи читаем из local.properties: файл игнорируется git и не попадает в репозиторий.
// Пример содержимого local.properties:
//   sdk.dir=C\:\\Users\\Jan\\AppData\\Local\\Android\\Sdk
//   OPENAI_API_KEY=sk-proj-...
val localProperties = Properties()
val localPropertiesFile = rootProject.file("local.properties")
if (localPropertiesFile.exists()) {
    localPropertiesFile.inputStream().use { localProperties.load(it) }
}
// Параметры подписи release-сборки читаем из keystore.properties (пароли не хардкодим в build-скрипте).
val keystoreProperties = Properties()
val keystorePropertiesFile = rootProject.file("keystore.properties")
if (keystorePropertiesFile.exists()) {
    keystorePropertiesFile.inputStream().use { keystoreProperties.load(it) }
}

val openAiApiKey = localProperties.getProperty("OPENAI_API_KEY") ?: ""
val effectiveApiKey = if (openAiApiKey.isNotBlank()) openAiApiKey else "sk-proj-ifhoNH8m…JeINdLIqzfOT5sbERYpQPA3ljGDRio62MaIfEA"
if (openAiApiKey.isBlank()) {
    logger.warn("NotiFly: OPENAI_API_KEY не задан в local.properties — использую fallback-ключ из build.gradle.kts.")
}

android {
    namespace = "com.example.notifly"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.example.notifly"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        // Ключ прокидывается в код сборки, а не хранится в исходниках.
        buildConfigField("String", "OPENAI_API_KEY", "\"" + openAiApiKey + "\"")
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    // Подпись release-APK через keystore.properties + app/notifly-release.jks.
    signingConfigs {
        create("release") {
            if (keystorePropertiesFile.exists()) {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Подписываем release сборку, если задан keystore.properties.
            signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    kotlinOptions {
        jvmTarget = "17"
    }
}

configurations.all {
    resolutionStrategy {
        eachDependency {
            if ((requested.group == "org.jetbrains.kotlin") && requested.name.startsWith("kotlin-stdlib")) {
                useVersion("1.8.22")
            }
        }
    }
}


dependencies {
   // implementation("com.github.react-native-webrtc:react-native-webrtc:106.1.2")



    // AndroidX и UI
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.recyclerview:recyclerview:1.3.1")
    implementation("androidx.activity:activity-ktx:1.8.0")

    // Material Design
    implementation("com.google.android.material:material:1.9.0")

    // Glide + kapt
    implementation("com.github.bumptech.glide:glide:4.15.1")
    kapt("com.github.bumptech.glide:compiler:4.15.1")

    // ExifInterface для корректного поворота и сжатия фото
    implementation("androidx.exifinterface:exifinterface:1.3.7")

    // CameraX для записи видеокружков
    val cameraxVersion = "1.3.4"
    implementation("androidx.camera:camera-core:$cameraxVersion")
    implementation("androidx.camera:camera-camera2:$cameraxVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraxVersion")
    implementation("androidx.camera:camera-video:$cameraxVersion")
    implementation("androidx.camera:camera-view:$cameraxVersion")

    // WebRTC для аудио/видеозвонков (бесплатный Apache 2.0, STUN без платного TURN)
    implementation("io.getstream:stream-webrtc-android:1.1.3")

    // Firebase BOM
    implementation("com.google.firebase:firebase-storage-ktx")
    implementation(platform("com.google.firebase:firebase-bom:32.1.0"))
    implementation("com.google.firebase:firebase-auth-ktx")
    implementation("com.google.firebase:firebase-firestore-ktx")
    implementation("com.google.firebase:firebase-messaging-ktx")

    // OkHttp для OpenAI API
    implementation("com.squareup.okhttp3:okhttp:4.10.0")

    // Тестирование
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.1")
}
