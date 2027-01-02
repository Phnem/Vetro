import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.sqldelight)
    alias(libs.plugins.apollo)
    alias(libs.plugins.baselineprofile)
}

val localProperties = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

fun oauthProp(name: String): String =
    System.getenv(name)
        ?.takeIf { it.isNotBlank() }
        ?: localProperties.getProperty(name, "")

// Device smoke uses one stable side-by-side package and never replaces the user's Vetro install.
val audiobookSmokeBuild = providers.gradleProperty("audiobookSmokeBuild").orNull == "true"

// Google Cast живёт в src/cast; без неё (F-Droid) вместо него src/nocast с пустой заглушкой.
val castEnabled = file("src/cast").isDirectory
if (castEnabled) apply(from = "src/cast/cast-deps.gradle")

sqldelight {
    databases {
        create("AnimeDatabase") {
            packageName.set("com.example.myapplication.data.local")
        }
    }
}

android {
    namespace = "com.phnem.vetro"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.phnem.vetro"
        minSdk = 26
        targetSdk = 36
        versionCode = 394
        versionName = "v3.8.14-Alpha"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Whisper (whisper.cpp) — только arm64: там есть dotprod/fp16, на остальных ABI меню честно
        // пишет «недоступно». Нативная часть всегда Release: в Debug ggml без оптимизаций медленнее в разы.
        externalNativeBuild {
            cmake {
                abiFilters += "arm64-v8a"
                arguments += listOf("-DCMAKE_BUILD_TYPE=Release", "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON")
            }
        }

        buildConfigField("String", "GITHUB_OWNER", "\"Phnem\"")
        buildConfigField("String", "GITHUB_REPO", "\"Vetro\"")
        buildConfigField("boolean", "AUDIOBOOKS_ENABLED", "true")
        // Адрес коллектора (Cloudflare Worker, tools/microml-collector). Сбор доступен только в сборке с подписью автора и только после согласия пользователя.
        buildConfigField("String", "MICROML_COLLECTOR_URL", "\"${oauthProp("MICROML_COLLECTOR_URL").ifBlank { "https://contrib.vetrostudio.bid" }}\"")
        buildConfigField(
            "String",
            "SHIKIMORI_CLIENT_ID",
            "\"${oauthProp("SHIKIMORI_CLIENT_ID")}\""
        )
        buildConfigField(
            "String",
            "SHIKIMORI_CLIENT_SECRET",
            "\"${oauthProp("SHIKIMORI_CLIENT_SECRET")}\""
        )
        buildConfigField(
            "String",
            "SHIKIMORI_REDIRECT_URI",
            "\"${oauthProp("SHIKIMORI_REDIRECT_URI")}\""
        )
        buildConfigField(
            "String",
            "MAL_CLIENT_ID",
            "\"${oauthProp("MAL_CLIENT_ID")}\""
        )
        buildConfigField(
            "String",
            "MAL_CLIENT_SECRET",
            "\"${oauthProp("MAL_CLIENT_SECRET")}\""
        )
        buildConfigField(
            "String",
            "MAL_REDIRECT_URI",
            "\"${oauthProp("MAL_REDIRECT_URI")}\""
        )
        buildConfigField(
            "String",
            "ANILIST_CLIENT_ID",
            "\"${oauthProp("ANILIST_CLIENT_ID")}\""
        )
        buildConfigField(
            "String",
            "ANILIST_CLIENT_SECRET",
            "\"${oauthProp("ANILIST_CLIENT_SECRET")}\""
        )
        buildConfigField(
            "String",
            "ANILIST_REDIRECT_URI",
            "\"${oauthProp("ANILIST_REDIRECT_URI")}\""
        )
        buildConfigField(
            "String",
            "SUPABASE_URL",
            "\"${oauthProp("SUPABASE_URL")}\""
        )
        buildConfigField(
            "String",
            "SUPABASE_ANON_KEY",
            "\"${oauthProp("SUPABASE_ANON_KEY")}\""
        )
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    sourceSets.getByName("main").java.srcDir(if (castEnabled) "src/cast/java" else "src/nocast/java")
    // libvetro_tunnel.so из соседнего репозитория Vetro Mind (tools/vca/sync-tunnel.ps1), в git не лежит.
    // Без неё сборка та же, только озвучка на ПК не предлагается.
    if (file("src/tunnel/jniLibs").isDirectory) sourceSets.getByName("main").jniLibs.srcDir("src/tunnel/jniLibs")
    // Generated, checksummed local TitleMatch pack; a clone without it uses the existing fallback.
    sourceSets.getByName("main").assets.srcDir(rootProject.file(
        providers.gradleProperty("titleMatchAssetsDir").getOrElse("tools/titlematch/.cache/releases/current/android-assets")
    ))
    // MicroML packs (core encoder + identity / catalog / experience). Same rule: no folder, no models, old behaviour.
    sourceSets.getByName("main").assets.srcDir(rootProject.file(
        providers.gradleProperty("microMlAssetsDir").getOrElse("tools/microml/.cache/releases/current/android-assets")
    ))

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // android.util.Log в JVM-тестах — заглушка вместо «not mocked»: сетевой код (локальный прокси
    // трансляции) тестируется целиком, а журнал в нём не главное.
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.all {
            it.systemProperty("titlematch.fixtureRoot", rootProject.file("tools/titlematch/.cache/benchmark-assets").absolutePath)
            // Пакеты MicroML и эталонные векторы из Python: тесты паритета пропускаются, если папки нет.
            it.systemProperty("microml.fixtureRoot", rootProject.file("tools/microml/.cache/releases/current").absolutePath)
            it.inputs.files(rootProject.fileTree("tools/microml/.cache/releases/current") { include("android-assets/**", "golden.json") })
            it.inputs.files(rootProject.fileTree("tools/titlematch/.cache/benchmark-assets") {
                include("feature-golden.json", "model.vtmf")
            })
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildTypes {
        debug {
            if (audiobookSmokeBuild) applicationIdSuffix = ".ab07smoke"
            if (providers.gradleProperty("microMlSmokeBuild").orNull == "true") applicationIdSuffix = ".micromlsmoke"
        }
        release {
            // Свои нативные библиотеки есть только под arm64. Папки x86 и x86_64 из зависимостей (zstd,
            // datastore, graphics-path) заставляли x86_64-устройства с трансляцией выбрать x86_64 и падать
            // с UnsatisfiedLinkError. armeabi-v7a остаётся: без неё 32-битные телефоны не могут обновиться
            // (движков распознавания, перевода и торрентов на них нет, как и раньше).
            ndk {
                abiFilters += "arm64-v8a"
                abiFilters += "armeabi-v7a"
            }
            if (audiobookSmokeBuild) {
                applicationIdSuffix = ".ab07smoke"
                signingConfig = signingConfigs.getByName("debug")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    packaging {
        jniLibs {
            // ONNX Runtime привозит библиотеки четырёх ABI; приложению нужен arm64 (x86_64 остаётся
            // только в debug для эмулятора, см. androidComponents ниже).
            excludes += setOf("**/armeabi-v7a/libonnxruntime*.so", "**/x86/libonnxruntime*.so")
            // Библиотеки в APK сжаты и распаковываются при установке. Несжатые грузились прямо из
            // APK, но торрент-движок (libtorrent + boost + OpenSSL) — 15 МБ машинного кода, сжатый —
            // 6 МБ: для APK, который скачивают с GitHub, размер загрузки важнее. Место на телефоне
            // после установки почти то же (APK + распакованная библиотека одного ABI).
            useLegacyPackaging = true
        }
    }
}

androidComponents {
    // Съёмка baseline profile и замеры ставятся рядом с боевым приложением, а не поверх него:
    // ./gradlew ... -PperfPackageSuffix=true
    finalizeDsl { dsl ->
        if (providers.gradleProperty("perfPackageSuffix").orNull == "true") {
            dsl.buildTypes
                .filter { it.name == "benchmarkRelease" || it.name == "nonMinifiedRelease" }
                .forEach { it.applicationIdSuffix = ".perf" }
        }
    }
    onVariants(selector().withBuildType("release")) { variant ->
        variant.packaging.jniLibs.excludes.add("**/x86_64/libonnxruntime*.so")
    }
}

kotlin {
    jvmToolchain(21)

    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}

configurations.all {
    resolutionStrategy {
        // Some libraries may bring Kotlin stdlib 2.x with a higher version.
        // Force stdlib artifacts to the compiler version. Mihon extensions are built against Kotlin
        // 2.4 and load into this classloader, so the stdlib must be at least that new.
        force("org.jetbrains.kotlin:kotlin-stdlib:${libs.versions.kotlin.get()}")
        force("org.jetbrains.kotlin:kotlin-stdlib-jdk7:${libs.versions.kotlin.get()}")
        force("org.jetbrains.kotlin:kotlin-stdlib-jdk8:${libs.versions.kotlin.get()}")
    }
}

dependencies {
    // 1. Compose: строго через BOM
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.compose.animation)
    debugImplementation(libs.compose.ui.tooling)

    // 2. Koin 4: строго через BOM
    implementation(platform(libs.koin.bom))
    implementation(libs.koin.android)
    implementation(libs.koin.androidx.compose)

    // 3. Coil 3
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    // 3b. Local player (isolated feature: com.example.myapplication.localplayer)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.exoplayer.dash)
    implementation(libs.media3.ui)
    implementation(libs.media3.ui.compose)
    implementation(libs.media3.session)
    implementation(libs.media3.inspector)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.exoplayer.workmanager)
    implementation(libs.media3.transformer)
    implementation(libs.jsoup)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.palette)

    // 4. Навигация, UI, Стейт
    implementation(libs.navigation.compose)
    implementation(libs.activity.compose)
    implementation(libs.datastore.preferences)
    // Ставит baseline profile (src/release/generated/baselineProfiles) при установке и первом
    // запуске: горячие пути старта и прокрутки компилируются заранее, а не интерпретируются.
    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":baselineprofile"))
    // Только ради версии нативной библиотеки (16 КБ страницы) — см. комментарий в каталоге.
    implementation(libs.androidx.graphics.path)
    implementation(libs.androidx.security.crypto)
    implementation(libs.tink.android)
    implementation(libs.backdrop)
    // QR с экрана Vetro Mind (озвучка на своём ПК).
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.zxing.core)

    // 5. AndroidX Core
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.biometric)
    implementation(libs.material)

    // 6. Supabase
    implementation(platform(libs.supabase.bom))
    implementation(libs.supabase.postgrest)
    implementation(libs.supabase.auth)
    implementation(libs.supabase.realtime)
    implementation(libs.supabase.storage)
    implementation(libs.supabase.functions)

    // 7. OkHttp, WorkManager
    // BOM выравнивает все модули okhttp3 по одной версии: Ktor тянет okhttp-sse 4.x, а он ссылается
    // на okhttp3.internal.Util, которого в OkHttp 5 нет (R8 падал на missing class, SSE упало бы в рантайме).
    implementation(platform(libs.okhttp.bom))
    implementation(libs.okhttp)
    // Расширения Mihon (manga/extensions): APK расширений собраны против этих библиотек и находят
    // их в загрузчике Vetro по имени. Версии не ниже, чем у keiyoushi (OkHttp 5, Kotlin 2.4).
    implementation(libs.okhttp.brotli)
    implementation(libs.okhttp.zstd)
    implementation(libs.zstd.kmp.okio)
    // Не ниже keiyoushi: расширения зовут API корутин 1.11 (runBlockingK), с 1.10 - NoSuchMethodError.
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.injekt.core) {
        exclude(group = "junit")
        exclude(group = "ch.qos.logback")
        exclude(group = "org.jetbrains.kotlin", module = "kotlin-test")
    }
    implementation(libs.androidx.preference)
    implementation(libs.kotlinx.serialization.protobuf)
    implementation(libs.kotlinx.serialization.json.okio)
    // Торрент-источники аудиокниг: движок libtorrent (Java-обёртка + нативные библиотеки телефонов;
    // x86_64 — только для эмулятора в debug, чтобы не раздувать релиз).
    implementation(libs.libtorrent4j)
    implementation(libs.libtorrent4j.android.arm64)
    debugImplementation(libs.libtorrent4j.android.x64)
    // Автоперевод манги: детектор текста и manga-ocr на устройстве (см. manga/translate).
    implementation(libs.onnxruntime.android)
    implementation(libs.work.runtime.ktx)
    // «Воспроизвести на…»: DLNA/UPnP — свой лёгкий клиент (media/remote/dlna). Google Cast лежит в
    // src/cast (см. castEnabled): F-Droid удаляет эту папку вместе с проприетарной зависимостью.
    implementation(libs.androidx.mediarouter)

    // 8. SQLDelight
    implementation(libs.sqldelight.android.driver)
    implementation(libs.sqldelight.coroutines)

    // 9. Kotlin Serialization + Immutable collections (Zero Jank)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.collections.immutable)

    // 11. Apollo (core:network; по умолчанию Apollo 4 использует OkHttp на Android)
    implementation(project(":core:network"))
    implementation(libs.apollo.runtime)

    // 12. Markdown renderer (GitHub changelog)
    implementation(libs.markdown.renderer)
    implementation(libs.markdown.renderer.m3)
    implementation(libs.markdown.renderer.coil3)

    // Test
    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303")
    // Тот же ONNX Runtime на ПК: конвейер перевода проверяется настоящими моделями (если они скачаны).
    testImplementation(libs.onnxruntime.jvm)
    testImplementation("io.ktor:ktor-client-mock")
    testImplementation(libs.okhttp.mockwebserver)
    // JVM SQLite driver — прогон SQLDelight-миграций в JUnit-тестах (не android-driver, тому
    // нужен Android runtime).
    testImplementation(libs.sqldelight.sqlite.driver)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.uiautomator)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    androidTestImplementation(libs.fastlane.screengrab)
    debugImplementation(libs.androidx.ui.test.manifest)
}

dependencies {
    // Эксперимент [11]: только проверка поддержки устройством (Media3 beta требует compileSdk 37).
    androidTestImplementation("com.google.android.gms:play-services-media-effect-enhancement:16.0.0-beta08")
}
