# Aurel Player

عميل Android أصلي قيد التطوير لخادم Aurel وJellyfin. المشروع مبني على [Findroid](https://github.com/jarnedemeulemeester/findroid) عند المراجعة `4d46fa4f955ea573f09b4682468f7c41e77591a8`، وتبقى شيفرته وترخيصه [GPL-3.0](LICENSE) جزءاً من هذا المستودع.

**الحالة:** استيراد تأسيسي غير جاهز للإصدار. لم تُنفّذ بعد جميع وظائف Aurel أو آلية تسجيل الدخول بالرابط أو الرجوع التلقائي للمحرك؛ ولم يُثبت دعم Android API 24–28. راجع [القرارات](docs/DECISIONS.md) و[اختبارات الأجهزة](docs/DEVICE_TESTS.md) لمعرفة القيود والاختبارات المطلوبة.

تستخدم قاعدة Findroid وحدات Kotlin وJetpack Compose وMedia3 وlibmpv وJellyfin Kotlin SDK. يتطلب البناء Android SDK وJDK كما هو محدد في إعدادات Gradle. لا تستخدم هذا الاستيراد كإصدار إنتاجي أو تفترض أنه اختُبر على جهازك.
