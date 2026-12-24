plugins { alias(libs.plugins.android.library) }
android {
    namespace = "io.github.arshia8058.navenza.common"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
dependencies { testImplementation(libs.junit) }
