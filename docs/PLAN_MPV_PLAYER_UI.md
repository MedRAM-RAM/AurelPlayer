# خطة: محرّك libmpv اختياري + واجهة مشغّل متقدمة

## الوضع الحالي
- `PlayerViewModel` مرتبط مباشرة بـ `ExoPlayer` (الحقل `player`)، و`PlayerSheet` يقرأ `player.currentTracks`.
- الواجهة (`PlayerScreen.kt` ~536 سطراً): زر رجوع، مسارات، خيارات، قفل، PiP، تقديم/إرجاع، شريط تقدم، الحلقة التالية.
- الإعدادات (`PlayerSettings`) ليس فيها اختيار محرّك.

---

## المرحلة 1: طبقة فصل المحرّك (أساس لكل شيء)
الهدف: أن لا تعرف الواجهة أي محرّك يعمل.

- واجهة `PlaybackEngine` في وحدة `player`:
  - الحالة (StateFlow): `isPlaying`, `position`, `duration`, `buffered`, `speed`, `videoSize`, `tracks` (صوت/ترجمة/فيديو)، `error`, `stats`.
  - الأوامر: `load(url, headers, startMs)`, `play/pause`, `seekTo`, `setSpeed`, `selectAudio/Subtitle`, `addExternalSubtitle`, `setSubtitleDelay`, `setAudioDelay`, `setSurface`, `release`.
  - نموذج مسارات موحّد `TrackInfo(id, type, lang, title, codec, channels, default, forced, external)` بدل `Tracks.Group`.
- `ExoEngine`: نقل الكود الحالي من `PlayerViewModel.buildPlayer` إليه دون تغيير السلوك.
- `PlayerViewModel` يتكلم مع `PlaybackEngine` فقط. تحديث `PlayerSheet` ليستعمل `TrackInfo`.
- اختبارات وحدة للـ ViewModel بمحرّك وهمي (Fake).

## المرحلة 2: إضافة libmpv
- **المكتبة**: تجنّب بناء mpv من المصدر. الخيارات:
  1. حزمة جاهزة (مثل `is.xyz.mpv` / `libmpv-android`) بعد فحص ترخيصها (GPL/LGPL) وتوافقها مع GPL-3.0 للمشروع.
  2. بناء `libmpv.so` من `mpv-android/buildscripts` في CI وتخزينه كأصل.
- **وحدة جديدة `:player-mpv`** (اختيارية الاعتماد). تفصل `.so` الكبيرة عن الباقي.
  - `MpvEngine` يطبّق `PlaybackEngine` عبر `MPVLib` (JNI): `command`, `setPropertyString`, `observeProperty`.
  - السطح: `SurfaceView` داخل `AndroidView` مع `mpv_set_wid` (وضع `gpu-next` + `vo=gpu`, `hwdec=mediacodec,mediacodec-copy`).
  - الترويسات: تمرير `Authorization` عبر `http-header-fields` (لا توكن في الرابط، التزاماً بقرار DECISIONS).
  - تحويل أحداث mpv (`track-list`, `time-pos`, `duration`, `pause`, `eof-reached`) إلى الحالة الموحّدة.
- **اختيار المحرّك** (`PlayerSettings.engine`): `AUTO` / `EXO` / `MPV`.
  - `AUTO`: Exo افتراضياً، والتحويل إلى mpv عند: خطأ فك AV1/HEVC/Dolby Vision، أو ترجمة ASS/PGS معقدة، أو مفعّل تأخير الترجمة، أو شيدرز.
  - مفتاح تبديل داخل المشغّل («شغّل بمحرّك آخر») يحفظ الموضع.
- **حجم APK**: تقسيم حسب ABI (موجود). مع mpv نتوقع +30 إلى 40 MB لكل ABI. خيار: نسخة `lite` بدون mpv ونسخة `full` في الإصدارات.
- **ما يفتحه mpv**: تأخير الترجمة والصوت، ASS كامل، تجاوز PGS، HDR tone-mapping، Anime4K، مطابقة الإطارات، تكبير جودة (scalers: ewa_lanczos)، deband، تفاعل كامل مع passthrough.

## المرحلة 3: واجهة المشغّل المتقدمة

### 3.1 التخطيط
- **شريط علوي**: رجوع، العنوان/الحلقة، ساعة/بطارية، شارة المحرّك والجودة (`4K · HDR10 · Direct`)، تشغيل خارجي، Cast.
- **وسط الشاشة**: تقديم/إرجاع (مع مدة قابلة للضبط)، تشغيل/إيقاف، السابق/التالي.
- **شريط التقدم**: معاينة مصغّرة للإطار (trickplay من Jellyfin)، علامات الفصول، شريط التخزين المؤقت، علامة المقدمة/الخاتمة، وقت متبقٍ ووقت الانتهاء المتوقع.
- **صف الأزرار السفلي** (قابل للتمرير أفقياً + قابل لإعادة الترتيب من الإعدادات):

| المجموعة | الأزرار |
|---|---|
| تشغيل | تكرار (لا شيء/حلقة/ملف)، تسريع، تقدّم إطار-بإطار، مؤقّت نوم، A-B loop |
| صوت وترجمة | مسارات الصوت، الترجمة، **تأخير الصوت**، **تأخير الترجمة**، تحميل ترجمة (ملف/بحث OpenSubtitles)، معادل/تضخيم صوت (حتى 200%)، تطبيع الصوت |
| صورة | نسبة العرض (Fit/Fill/Stretch/16:9/4:3/مخصص)، تدوير الشاشة، قصّ الحواف السوداء، سطوع/تباين/تشبّع/ألوان، تبديل HDR/tone-mapping، الشيدرز |
| تنقّل | الفصول، قائمة الحلقات، المقاطع (تخطّي مقدمة/خاتمة)، الذهاب إلى وقت محدد |
| نظام | PiP، قفل الشاشة، خلفية صوت فقط، لقطة شاشة، مشاركة، تشغيل خارجي، معلومات تقنية (Stats)، تبديل المحرّك، فتح الإعدادات |

### 3.2 البنية في الكود
- تقسيم `PlayerScreen.kt` إلى ملفات: `TopBar`, `CenterControls`, `SeekBar`, `ButtonRow`, `GestureLayer`, `Overlays`.
- `PlayerSheet` يصبح مجموعة صفحات (`AudioPage`, `SubtitlePage`, `VideoPage`, `SpeedPage`, `ChaptersPage`, `EpisodesPage`, `AdvancedPage`) داخل لوحة جانبية في الوضع الأفقي وورقة سفلية في العمودي.
- نموذج `PlayerAction` (enum) لكل زر + `PlayerSettings.buttons: List<PlayerAction>` لترتيبها وإخفائها.
- أيقونات جديدة في `Icons.kt` (لا مكتبة icons-extended كاملة لتفادي تضخّم الحجم).

### 3.3 الإيماءات والتحكم
- موجودة: نقر مزدوج، سحب بحث، صوت (يمين)، سطوع (يسار)، قرص، ضغط مطوّل للسرعة، قفل.
- إضافة: مؤشر مرئي لكل إيماءة، إيماءة لتغيير تأخير الترجمة، مفاتيح لوحة/جويستيك/ريموت (مسافة، أسهم، N/P، S للترجمة)، دعم أزرار الوسائط في سماعات البلوتوث.
- الاتجاه: التحكمات تبقى LTR، وبقية النصوص تتبع RTL (قرار موجود).

### 3.4 الحالات الخاصة
- شاشات عريضة/طيّ (Fold) والتابلت: لوحة جانبية بدل الورقة.
- وضع الخلفية: خدمة `MediaSessionService` وإشعار وسائط ومشغّل مصغّر (يغلق بند «Not done yet»).
- Android TV لاحقاً: نفس الأوامر بتنقّل D-pad (خارج هذه الخطة).

## المرحلة 4: الاختبار والإصدار
- إكمال `docs/DEVICE_TESTS.md` وإضافة بنود: كل ميزة mpv، التبديل بين المحرّكين مع حفظ الموضع، ASS/PGS، AV1، Dolby Vision، HDR، تأخير الترجمة، الخلفية، PiP مع mpv.
- اختبارات Compose للأزرار وترتيبها، واختبارات وحدة للتحويل بين `TrackInfo` وحالات المحرّكين.
- CI: بناء متغيّرين (`full` فيه mpv و`lite`).
- إصدار تجريبي (1.1.0-beta) قبل تثبيته.

## ترتيب التنفيذ المقترح
1. المرحلة 1 كاملة (يومان تقريباً، دون تغيير مرئي للمستخدم).
2. نصف المرحلة 3 (إعادة تقسيم الواجهة + الأزرار التي لا تحتاج mpv: تكرار، مؤقّت نوم، A-B، فصول، قائمة حلقات، معاينة trickplay).
3. المرحلة 2 (mpv) مع الأزرار التي تعتمد عليه (تأخير الترجمة والصوت، شيدرز، HDR).
4. وضع الخلفية والإشعار.
5. المرحلة 4.

## المخاطر والقرارات المطلوبة
- **الترخيص**: libmpv مرخّص LGPL/GPL حسب البناء. يلزم التأكد من توافقه مع GPL-3.0.
- **الحجم**: +30–40 MB. هل نقبله أم نفصل نسختين؟
- **mpv و PiP/الإشعار**: يحتاج عملاً إضافياً لأن MediaSession مرتبط بـ ExoPlayer؛ الحل غلاف `Player` من Media3 (`SimpleBasePlayer`) فوق `PlaybackEngine`.
- **الأداء على الأجهزة الضعيفة**: `gpu-next` ثقيل؛ يلزم ملف أداء «خفيف» افتراضي.
