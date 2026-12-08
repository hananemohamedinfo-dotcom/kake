# ربط مشروع Firebase (`kake-app-7f4dd`) وGoogle AdMob

تم تجهيز مشروع **KAKÉ (`com.kakeatelier.bridges`)** مسبقاً لدعم مشروع Firebase الخاص بك تلقائياً:
- **Project Name:** `kake app`
- **Project ID:** `kake-app-7f4dd`
- **Project Number:** `92749335488`
- **Android Package Name:** `com.kakeatelier.bridges` (وفي وضع Debug: `com.kakeatelier.bridges.debug`)

---

## 1. تفعيل Firebase في 3 خطوات (دقيقة واحدة)
1. افتح مشروعك **`kake-app-7f4dd`** في [Firebase Console](https://console.firebase.google.com/project/kake-app-7f4dd/overview).
2. اضغط **Add app > Android**:
   - أدخل **Android package name:** `com.kakeatelier.bridges`
   - أدخل **App nickname:** `KAKÉ Bridges`
3. حمّل ملف **`google-services.json`** وضعه مباشرة داخل المجلد:
   ```text
   C:\Users\HP\.gemini\antigravity\scratch\kake-bridges\app\google-services.json
   ```
   *(فور وضع الملف، يقوم `app/build.gradle.kts` تلقائياً بتفعيل `google-services` و`Firebase Analytics` بدون أي تعديل إضافي في الكود!)*

---

## 2. ربط Firebase بـ Google AdMob (للإعلانات والربح)
> ملاحظة مهمة: الإعلانات والربح تأتي من حساب **Google AdMob**، ثم نربط AdMob بمشروع Firebase **`kake-app-7f4dd`** للحصول على تقارير مجانية ودقيقة للأرباح والاحتفاظ بالمستخدمين.

1. أنشئ التطبيق في [Google AdMob](https://admob.google.com) واربطه بمشروع Firebase **`kake-app-7f4dd`** من قسم `App settings > Link to Firebase`.
2. أنشئ 3 وحدات إعلانية في AdMob:
   - **Banner** (Anchored Adaptive Banner)
   - **Interstitial** (بحد صارم 4 دقائق داخل الكود)
   - **Rewarded** (للتلميحات الذكية + فتح ثيم الأرز المشمس)
3. ضع **AdMob App ID** الحقيقي في `app/src/main/AndroidManifest.xml` (سطر `APPLICATION_ID`)، وضع الوحدات الثلاث في `app/src/main/java/com/kakeatelier/bridges/monetization/AdConfig.kt` (`PROD_BANNER_ID`, `PROD_INTERSTITIAL_ID`, `PROD_REWARDED_ID`).
4. أضف سطر الناشر الخاص بك في `docs/app-ads.txt` وارفع مجلد `docs/` على GitHub Pages مجاناً.
