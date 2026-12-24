plugins { alias(libs.plugins.android.library) }
android {
    namespace = "io.github.arshia8058.navenza.extensions"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
dependencies {
    implementation(project(":common"))
    testImplementation(libs.junit)
}
