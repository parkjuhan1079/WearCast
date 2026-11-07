import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// local.properties 파일에서 API 키를 읽는다. (이 파일은 .gitignore에 있어서 저장소에 올라가지 않는다)
val localProperties = Properties()
val localPropertiesFile = rootProject.file("local.properties")
if (localPropertiesFile.exists()) {
    localPropertiesFile.inputStream().use { localProperties.load(it) }
}
val openWeatherApiKey: String = localProperties.getProperty("OPENWEATHER_API_KEY", "")

android {
    namespace = "com.juhan.wearcast"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.juhan.wearcast"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // 코드에서 BuildConfig.OPENWEATHER_API_KEY 로 읽을 수 있게 만든다.
        buildConfigField("String", "OPENWEATHER_API_KEY", "\"$openWeatherApiKey\"")
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    // 화면
    implementation(libs.activity.ktx)
    implementation(libs.appcompat)
    implementation(libs.constraintlayout)
    implementation(libs.material)
    implementation(libs.fragment)
    implementation(libs.recyclerview)
    implementation(libs.viewpager2)
    implementation(libs.swiperefreshlayout) // 아래로 당겨 새로고침

    // LiveData / ViewModel
    implementation(libs.lifecycle.livedata)
    implementation(libs.lifecycle.viewmodel)

    // Room (Java라서 annotationProcessor 사용)
    implementation(libs.room.runtime)
    annotationProcessor(libs.room.compiler)

    // 네트워크: Retrofit + Gson
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)

    // 위치
    implementation(libs.play.services.location)

    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
}
