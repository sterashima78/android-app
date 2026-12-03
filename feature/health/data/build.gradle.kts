plugins {
  id("com.android.library")
}

android {
  namespace = "dev.terashima.yomitorirss.feature.health.data"
  compileSdk = 37

  defaultConfig {
    minSdk = 35
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
}

dependencies {
  implementation("androidx.work:work-runtime-ktx:2.11.2")
  implementation(project(":feature:health:domain"))
  implementation("androidx.health.connect:connect-client:1.1.0")
  implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

  testImplementation(libs.junit4)
}
