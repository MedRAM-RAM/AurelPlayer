# Stremio Player (Android APK)

تطبيق Android احترافي مبني بـ **Kotlin + Jetpack Compose** يعمل كعميل لـ **إضافات Stremio (Stremio addons)**.
يمكنك تثبيت أي إضافة Stremio متوافقة من رابطها، تصفّح الكتالوجات، عرض التفاصيل، جلب البثوث والترجمات، وتشغيل البث المباشر بمشغّل **ExoPlayer (Media3)** مدمج، أو فتحه في مشغّل خارجي.

## الميزات

- **مدير إضافات**: إضافة/إزالة/تفعيل/تعطيل/تحديث أي إضافة Stremio من رابط `manifest.json` أو `stremio://`.
- **دعم بروتوكول Stremio الكامل**: `catalog`, `meta`, `stream`, `subtitles`, `addon_catalog`.
- **كتالوجات** مع بحث وصفحات (paging) وفلترة حسب نوع المحتوى.
- **بثوث من عدة إضافات** بالتوازي، مع احترام `idPrefixes`.
- **أنواع البث**: رابط مباشر (`url`)، YouTube (`ytId`)، تورنت (`infoHash` -> magnet)، خارجي (`externalUrl`).
- **ترجمات**: ترجمات من إضافات `subtitles` + ترجمات مدمجة داخل البث، مع تحميل تلقائي في المشغّل.
- **مشغّل فيديو** ExoPlayer يدعم MP4/HLS/DASH وترجمات SRT/VTT/ASS/TTML وتمرير headers.
- **الحلقات** للمسلسلات (videos) مع اختيار الموسم/الحلقة.
- **Deep link**: تثبيت الإضافة عبر `stremio://...`.
- **تخزين محلي** عبر Jetpack DataStore، بدون حساب أو خادم.
- تصميم Material 3 داكن، دعم RTL، متعدد اللغات (واجهة عربية).

## تشغيل التطبيق

### من Android Studio
1. افتح المجلد `StremioPlayer` في Android Studio (Ladybug+).
2. انتظر Gradle sync.
3. `Run` → اختر جهازًا/محاكيًا (API 24+).
4. أو `Build` → `Build Bundle(s)/APK(s)` → `Build APK(s)`. الملف في `app/build/outputs/apk/debug/`.

### بناء APK من الطرفية
```bash
# JDK 17 + Android SDK + Gradle 8.9
export ANDROID_HOME=/opt/android-sdk
./gradlew assembleRelease      # app/build/outputs/apk/release/ (signed with the committed debug.keystore)
```

### على GitHub
`.github/workflows/release.yml` يبني APK (release) وينشره في **Releases** تلقائيًا عند كل push إلى `main`، أو يدويًا من `Actions` → `Build and Release APK` → `Run workflow`.
التوقيع بمفتاح ثابت `app/debug.keystore` (مناسب للتثبيت المباشر وليس لـ Play Store).

## استخدام التطبيق

1. اضغط **إضافة إضافة** وأدخل رابط `https://example.com/manifest.json` (أو `stremio://...`).
2. افتح الإضافة → اختر **كتالوج** → تصفّح/ابحث.
3. افتح عنصرًا → **البثوث** → **تشغيل** (مدمج) أو **فتح خارجيًا**.

## ملاحظة حول التورنت
بثوث `infoHash` تُحوّل إلى روابط `magnet:`. لتشغيلها داخل التطبيق يلزم محرّك تورنت أو خادم Stremio streaming؛
حاليًا تُفتح في مشغّل خارجي يدعم التورنت. البث المباشر عبر رابط مباشر (`url`) يُشغّل مباشرة في ExoPlayer.

## البنية
```
app/src/main/java/com/stremio/player/
├── data/
│   ├── model/        # نماذج بروتوكول Stremio (kotlinx.serialization)
│   ├── remote/       # StremioAddonClient (OkHttp) - عميل البروتوكول
│   ├── local/        # AddonStore (Jetpack DataStore)
│   └── repository/   # AddonRepository (تجميع عبر الإضافات)
├── di/               # AppContainer (DI يدوي)
├── ui/
│   ├── screens/      # شاشات Compose
│   ├── components/   # مكوّنات مشتركة
│   ├── player/       # مشغّل ExoPlayer
│   ├── viewmodel/    # ViewModels + StateFlow
│   └── theme/        # Material 3
└── MainActivity.kt
```

## التقنيات
Kotlin 1.9.24 • Jetpack Compose (BOM 2024.06.00) • Material3 • OkHttp • kotlinx.serialization •
Coroutines/Flow • ViewModel • Jetpack DataStore • Coil • AndroidX Media3 ExoPlayer • Gradle KTS.
