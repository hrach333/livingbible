import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

val isLinuxHost = System.getProperty("os.name").startsWith("Linux", ignoreCase = true)
val packageDescriptionLanguage = providers
    .gradleProperty("packageDescriptionLanguage")
    .orElse(if (isLinuxHost) "ru" else "en")
val packageDescription = packageDescriptionLanguage.map { language ->
    when (language.lowercase()) {
        "ru" -> "Приложение для чтения Библии с переводами, поиском и настройками отображения текста."
        "en" -> "Bible reader application with translations, search and text display settings."
        else -> error("Unsupported packageDescriptionLanguage='$language'. Use 'ru' or 'en'.")
    }
}

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.composeHotReload)
}

kotlin {
    jvmToolchain(21)

    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }
    
    jvm()
    
    sourceSets {
        androidMain.dependencies {
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.androidx.activity.compose)
        }
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.components.resources)
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.androidx.lifecycle.viewmodelCompose)
            implementation(libs.androidx.lifecycle.runtimeCompose)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
        jvmMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.kotlinx.coroutinesSwing)
            implementation(libs.sqlite.jdbc)
            implementation(libs.vlcj)
        }
    }
}

android {
    namespace = "com.example.livingbible"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.example.livingbible"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 121
        versionName = "1.2.1"
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    debugImplementation(libs.compose.uiTooling)
}

compose.desktop {
    application {
        mainClass = "com.example.livingbible.MainKt"
        jvmArgs("-Dsun.awt.X11.XWMClass=LivingBible")

        nativeDistributions {
            modules("java.sql", "java.net.http", "java.prefs", "java.desktop")
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb, TargetFormat.Rpm)
            packageName = "Living Bible"
            packageVersion = "1.2.1"
            description = packageDescription.get()
            vendor = "LivingBible"

            linux {
                packageName = "livingbible"
                shortcut = true
                appCategory = "Education"
                menuGroup = "Education"
                debMaintainer = "Hrach"
                rpmLicenseType = "Proprietary"
                iconFile.set(project.layout.projectDirectory.file("src/commonMain/composeResources/drawable/mai_icon.png"))
            }
            windows {
                menuGroup = "LivingBible"
                upgradeUuid = "f0b58b4a-4525-4566-9ad3-5d6f49ed31b5"
                iconFile.set(project.layout.projectDirectory.file("src/commonMain/composeResources/drawable/main_icon.ico"))
            }
        }
    }
}
