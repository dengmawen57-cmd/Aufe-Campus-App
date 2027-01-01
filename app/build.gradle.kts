plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "cn.aufe.campus"
    compileSdk = 36

    defaultConfig {
        applicationId = "cn.aufe.campus"
        minSdk = 24
        targetSdk = 34
        versionCode = 103
        versionName = "1.33.0"
    }

    /**
     * 固定签名 —— 在线更新能不能覆盖安装，全看这一处。
     *
     * 密钥存在 app/keystore/debug.keystore，跟着源码走，
     * 换电脑、换工程副本都是同一把钥匙，签出来的包证书一致。
     * 千万别删、别换：换了老用户点更新会报「应用未安装」，
     * 只能卸载重装（数据全丢）。
     */
    signingConfigs {
        create("release") {
            storeFile = file("keystore/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // 让 assembleRelease 直接产出已签名、已对齐的包，不用再手动跑 apksigner
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    buildFeatures {
        compose = true
    }

    

    packaging {
        resources.excludes.add("/META-INF/{AL2.0,LGPL2.1}")
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation(platform("androidx.compose:compose-bom:2025.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.9.8")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.webkit:webkit:1.13.0")
    implementation("javax.inject:javax.inject:1")
    // 学习通作业列表是服务端渲染的 HTML，需要在 IO 线程解析（v1.16.3 起不再用 WebView 导航）
    implementation("org.jsoup:jsoup:1.17.2")
    // 加密存储登录凭据（实现免重复输入的持久登录）
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    // 快递助手 / U净洗衣
    implementation("androidx.datastore:datastore-preferences:1.2.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("androidx.work:work-runtime-ktx:2.11.2")
    implementation("io.github.kyant0:backdrop:1.0.6")
    implementation("io.github.kyant0:shapes:1.2.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("androidx.camera:camera-core:1.4.1")
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("androidx.camera:camera-view:1.4.1")
    implementation("com.alipay.sdk:alipaysdk-android:15.8.36")
    implementation("com.google.android.gms:play-services-location:21.3.0")
    // 桌面小组件：Glance（Compose 风格 AppWidget，支持深浅色与滚动网格）
    implementation("androidx.glance:glance-appwidget:1.1.0")
    // 学科竞赛（创新创业管理平台）：完整的 WebView 承载模块，见 modules/competition
    implementation(project(":competition"))

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20231013")
}

tasks.withType<Test> {
    testLogging { showStandardStreams = true }
}
