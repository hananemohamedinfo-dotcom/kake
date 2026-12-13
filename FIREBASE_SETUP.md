# التحكم الكامل في Google AdMob عبر Firebase Remote Config (`kake-app-7f4dd`)

تم ربط تطبيق **KAKÉ (`com.kakeatelier.bridges`)** بالكامل مع **Firebase Remote Config** و**Firebase Analytics** على مشروعك المجاني:
- **Project Name:** `kake app`
- **Project ID:** `kake-app-7f4dd`
- **Project Number:** `92749335488`
- **Android Package Names:**
  - للنسخة النهائية (Release): `com.kakeatelier.bridges`
  - لنسخة الاختبار (Debug): `com.kakeatelier.bridges.debug`

---

## 1. تحديث ملف `google-services.json` (خطوة واحدة مهمة)
> الملف الحالي `google-services.json` يحتوي على `com.kakeatelier.bridges.audio` فقط. لتفعيل Firebase Remote Config مباشرة على التطبيق:
1. افتح مشروعك **`kake-app-7f4dd`** في [Firebase Console](https://console.firebase.google.com/project/kake-app-7f4dd/settings/general).
2. اضغط **Add app > Android** وأضف:
   - التطبيق الأول: **`com.kakeatelier.bridges`** (لـ Google Play)
   - التطبيق الثاني (اختياري للتجربة الفورية على هاتفك): **`com.kakeatelier.bridges.debug`**
3. حمّل ملف **`google-services.json`** الجديد وضعه في:
   ```text
   C:\Users\HP\.gemini\antigravity\scratch\kake-bridges\app\google-services.json
   ```
   *(يتعرف `app/build.gradle.kts` عليه تلقائياً ويفعّل Firebase بدون أي تعديل برمجي!)*

---

## 2. جميع مفاتيح التحكم بالإعلانات في Firebase Remote Config
افتح **Firebase Console → Engage → Remote Config** (أو استورد الملف الجاهز `firebase_remote_config_template.json`) وأضف هذه المفاتيح للتحكم الفوري بكل شيء عن بُعد بدون تحديث التطبيق على المتجر:

| اسم المفتاح (Parameter Key) | النوع | القيمة الافتراضية | الوظيفة |
| :--- | :--- | :--- | :--- |
| `ads_enabled` | Boolean | `true` | **الزر الرئيسي لتشغيل أو إيقاف جميع الإعلانات فوراً** (`false` يوقف البانر والبينّي والمكافآت في كل الهواتف). |
| `ads_test_mode` | Boolean | `true` | **تبديل فوري بين إعلانات التجربة Test Ads والإعلانات الحقيقية** (`true` = Test Ads، `false` = إعلانات الربح الحقيقية). |
| `admob_banner_enabled` | Boolean | `true` | تشغيل/إيقاف الإعلان الشريطي (Banner) أسفل الشاشة الرئيسية. |
| `admob_interstitial_enabled` | Boolean | `true` | تشغيل/إيقاف الإعلان البيني (Interstitial) بعد الفوز. |
| `admob_rewarded_enabled` | Boolean | `true` | تشغيل/إيقاف إعلانات المكافأة (Rewarded) للتلميحات وثيم الأرز. |
| `admob_banner_unit_id` | String | `ca-app-pub-3940256099942544/6300978111` | معرّف وحدة Banner الحقيقية من AdMob (تُفعّل عندما يكون `ads_test_mode = false`). |
| `admob_interstitial_unit_id` | String | `ca-app-pub-3940256099942544/1033173712` | معرّف وحدة Interstitial الحقيقية من AdMob. |
| `admob_rewarded_unit_id` | String | `ca-app-pub-3940256099942544/5224354917` | معرّف وحدة Rewarded الحقيقية من AdMob. |
| `interstitial_cooldown_seconds` | Number | `240` | أقل فاصل زمني بالثواني بين كل إعلان بيني وآخر (الحد الأدنى الآمن 30 ثانية، والموصى به 240 ثانية). |
| `interstitial_every_n_levels` | Number | `2` | عرض الإعلان البيني مرة كل `N` مراحل مكتملة كحد أقصى. |
| `privacy_policy_url` | String | `""` (فارغ) | رابط سياسة الخصوصية الخارجي (HTTPS). إذا تُرك فارغاً، يفتح التطبيق صفحة سياسة الخصوصية المدمجة ثنائية اللغة بدون أي خطأ 404. |

---

## 3. ملاحظة مهمة حول `APPLICATION_ID` في Google AdMob
- معرف التطبيق (`com.google.android.gms.ads.APPLICATION_ID` داخل `app/src/main/AndroidManifest.xml`) يُقرأ من Google Mobile Ads عند إقلاع التطبيق ولا يمكن تغييره من Remote Config (قيد من Google SDK نفسه).
- قبل رفع النسخة النهائية `.aab` على Google Play، ضع **AdMob App ID** الخاص بك هناك لمرة واحدة فقط (`ca-app-pub-XXXXXXXXXXXXXXXX~YYYYYYYYYY`)، وبعدها يمكنك تغيير **كل الوحدات الإعلانية، التشغيل/الإيقاف، ووضع الاختبار** بالكامل من لوحة Firebase Remote Config في أي وقت!
