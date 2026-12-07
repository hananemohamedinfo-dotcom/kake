# KAKÉ — Pure Logic Bridges (`com.kakeatelier.bridges`)
# دليل الإطلاق الشامل لمتجر Google Play + حزمة ASO (6 لغات)
# Complete Google Play Launch Kit & 6-Language ASO Playbook

> **الهدف من هذا الدليل:** خطوات عملية واضحة ومباشرة لنشر **KAKÉ** على Google Play بدون أي تكاليف خوادم شهرية (Zero-Cost Forever)، مع توافق قانوني كامل مع سياسات Google Play وAdMob وGDPR/CCPA، وتحقيق أعلى عائد إعلاني ممكن في أسواق Tier-1.

---

## 0. خريطة الطريق السريعة قبل النشر (Quick Pre-Launch Checklist)

1. **استضافة موقع الخصوصية مجاناً عبر GitHub Pages** (`docs/index.html`, `docs/privacy.html`, `docs/app-ads.txt`).
2. **إنشاء حساب وتطبيق في Google AdMob** وتفعيل رسائل الموافقة (UMP GDPR + US State Privacy)، ثم استبدال معرّفات الاختبار في `AndroidManifest.xml` و`AdConfig.kt`.
3. **إنشاء منتج الشراء داخل التطبيق (`remove_ads_forever`)** في Google Play Console.
4. **توليد مفتاح التوقيع (`keytool`)** وبناء حزمة الإصدار الموقّعة (`.aab`).
5. **إكمال نماذج السياسات** (Data Safety، التصنيف العمري IARC، الفئة العمرية +13، إقرار الإعلانات).
6. **تنفيذ خطة الاختبار المغلق (12 مختبراً لمدة 14 يوماً)** لحسابات المطورين الشخصية، ثم طلب الوصول للإنتاج (Production Access).
7. **إعداد الوساطة الإعلانية (AdMob Bidding: AppLovin / Mintegral)** لرفع الـ eCPM بعد النشر.

---

## 1. استضافة الموقع والخصوصية مجاناً للأبد (GitHub Pages Setup)

المجلد `docs/` جاهز بالكامل (صفحة الهبوط `index.html` + سياسة الخصوصية بالإنجليزية والعربية `privacy.html` + ملف `app-ads.txt`):

1. أنشئ مستودعاً عاماً على GitHub (مثال: `kake-bridges`) وارفع مجلد `docs/`.
2. من إعدادات المستودع: **Settings → Pages → Source: Deploy from a branch → Branch: `main` / Folder: `/docs` → Save**.
3. سيصبح رابط موقعك:
   - الموقع الرئيسي: `https://<username>.github.io/kake-bridges/`
   - سياسة الخصوصية: `https://<username>.github.io/kake-bridges/privacy.html`
4. **ملاحظة ذهبية لملف `app-ads.txt`:**
   بروتوكول IAB يفحص ملف `app-ads.txt` على **الجذر الرئيسي للنطاق** (`https://<username>.github.io/app-ads.txt`). لذلك أنشئ مستودعاً باسم `<username>.github.io` وضع فيه ملف `app-ads.txt` مباشرةً في الجذر، وأدخل `https://<username>.github.io/` كـ **Developer Website** في Google Play Console حتى يوثّق AdMob ملفك بنسبة 100%.
5. **قبل النشر:** استبدل `support@kakeatelier.example` في `docs/index.html` و`docs/privacy.html` ببريد الدعم الرسمي، وحدّث ثابت `PRIVACY_POLICY_URL` في `AdConfig.kt` إذا تغيّر اسم المستخدم على GitHub.

---

## 2. حزمة تحسين المتجر لـ 6 لغات (6-Language ASO Metadata)

> **ضوابط Google Play المطبّقة بدقة:**
> - **العنوان (App Title):** ≤ 30 حرفاً (بدون رموز تعبيرية مزعجة أو ادعاءات ممنوعة مثل `#1` أو `Best`).
> - **الوصف المختصر (Short Description):** ≤ 80 حرفاً.
> - **الوصف الطويل (Long Description):** كلمات مفتاحية طبيعية عالية التحويل ومنخفضة المنافسة في أسواق Tier-1 (`Hashi`, `Hashiwokakero`, `logic bridges`, `no-guess puzzle`, `offline daily logic`).

---

### 2.1 English (`en-US` — Primary Tier-1: US, UK, CA, AU)
- **Title (26/30 chars):**
  `KAKÉ: Logic Bridges Puzzle`
- **Short Description (75/80 chars):**
  `Connect numbered islands with pure logic. Zero-guess Hashi puzzles offline.`
- **Long Description:**
  ```text
  KAKÉ is a quiet, offline-first Hashiwokakero (Logic Bridges) puzzle crafted for thinkers who value clean deduction over guesswork.

  Connect numbered islands horizontally and vertically using single or double bridges until every island matches its target count and all islands form a single connected network. Bridges may never cross.

  EVERY BOARD IS 100% PURE LOGIC — ZERO GUESSING
  Before a puzzle reaches your screen, KAKÉ's built-in human deduction solver verifies that it can be solved step by step without trial and error. When you pause on a tricky board, tap Hint to see the exact logical rule—such as forced neighbors, exact saturation, mandatory bridges, or isolation avoidance—instead of a blind spoiler.

  DAILY PUZZLES & MONTHLY ARCHIVE
  - A deterministic daily Hashi puzzle every calendar day, 100% playable offline.
  - Build a calm daily streak and stamp completed days in the monthly archive.
  - Five carefully balanced board sizes: Zen (6×6), Calm (7×9), Craft (9×11), Deep (10×13), and Master (11×15).

  DESIGNED FOR FOCUS
  - Crisp Maritime Porcelain & Indigo drafting board with Deep Harbor dark mode and unlockable Sunlit Cedar paper.
  - Drag to draw bridges or tap to cycle 1, 2, or erase, with pinch-to-zoom, undo, and long-press cluster highlight.
  - Subtle procedural tactile woodblock sound and optional haptics—no distracting pop-ups, no energy timers, and no account required.

  Available in English, Deutsch, Français, 日本語, Español, and العربية.
  ```

---

### 2.2 German (`de-DE` — Tier-1 DACH: DE, AT, CH)
- **Title (27/30 chars):**
  `KAKÉ: Logik-Brücken (Hashi)`
- **Short Description (74/80 chars):**
  `Verbinde Inseln mit reiner Logik. Offline Hashiwokakero-Rätsel ohne Raten.`
- **Long Description:**
  ```text
  KAKÉ ist ein ruhiges, vollständig offline spielbares Hashiwokakero-Logikrätsel (Brückenrätsel) für alle, die echte Deduktion statt Raten schätzen.

  Verbinde nummerierte Inseln waagerecht oder senkrecht mit einfachen oder doppelten Brücken, bis jede Insel genau ihre Zielzahl erreicht und alle Inseln ein einziges zusammenhängendes Netz bilden. Brücken dürfen sich niemals kreuzen.

  100 % REINE LOGIK — OHNE RATEN
  Jedes Spielfeld wird vorab durch unseren logischen Löser geprüft, sodass es garantiert ohne Ausprobieren lösbar ist. Wenn du einmal nicht weiterkommst, erklärt dir der Hinweis genau die nächste menschliche Schlussfolgerung (z. B. erzwungene Nachbarn, Sättigung oder Vermeidung isolierter Gruppen), statt nur blind eine Brücke zu setzen.

  TAGESRÄTSEL & MONATSARCHIV
  - Jeden Tag ein neues, deterministisches Tagesrätsel — komplett offline spielbar.
  - Verfolge deine Serie und stemple gelöste Tage im Monatsarchiv ab.
  - Fünf ausgewogene Größen: Zen (6×6), Ruhig (7×9), Handwerk (9×11), Tief (10×13) und Meister (11×15).

  RUHIGE GESTALTUNG FÜR KONZENTRATION
  - Klare Porzellan-Indigo-Optik, echter Dunkelmodus (Deep Harbor) und freischaltbares Zedernpapier (Sunlit Cedar).
  - Intuitive Steuerung per Ziehen oder Tippen, Zoomen, Rückgängig und Gruppen-Hervorhebung per langem Drücken.
  - Dezente akustische Rückmeldung, kein Konto erforderlich, keine künstlichen Energie-Timer.
  ```

---

### 2.3 French (`fr-FR` — Tier-1 FR, BE, CH, CA-FR)
- **Title (27/30 chars):**
  `KAKÉ : Ponts Logiques Hashi`
- **Short Description (73/80 chars):**
  `Reliez les îles par pure déduction. Puzzles Hashi hors ligne sans hasard.`
- **Long Description:**
  ```text
  KAKÉ est un jeu de logique Hashiwokakero (Ponts logiques) calme et jouable hors ligne, conçu pour les amateurs de déduction pure sans devinette.

  Reliez les îles numérotées horizontalement ou verticalement à l'aide d'un ou deux ponts afin que chaque île corresponde exactement à son chiffre et que l'ensemble forme un seul réseau continu, sans jamais croiser deux ponts.

  100 % DÉDUCTION PURE — ZÉRO HASARD
  Chaque grille est vérifiée par notre solveur logique avant de s'afficher : aucune tentative à l'aveugle n'est nécessaire. En cas de blocage, l'indice expliqué vous montre la règle logique exacte (voisin unique, saturation, pont obligatoire ou règle d'anti-isolement) pour progresser réellement.

  DÉFI QUOTIDIEN ET ARCHIVES
  - Une nouvelle grille quotidienne identique pour tous, jouable hors ligne.
  - Validez vos jours dans le calendrier mensuel et entretenez votre série.
  - Cinq formats progressifs : Zen (6×6), Calme (7×9), Atelier (9×11), Profond (10×13) et Maître (11×15).

  CONÇU POUR LA SÉRÉNITÉ
  - Trois thèmes soignés : Porcelaine Indigo, Port Nocturne (mode sombre) et Cèdre Solaire.
  - Commandes fluides par glisser ou toucher, zoom par pincement, annulation illimitée et surbrillance de groupe.
  - Sans compte utilisateur, sans jauge d'énergie et entièrement jouable sans connexion.
  ```

---

### 2.4 Japanese (`ja-JP` — Tier-1 Japan, Hashi homeland)
- **Title (14/30 chars):**
  `KAKÉ：純論理・橋をかけろ`
- **Short Description (39/80 chars):**
  `推測ゼロの純粋ロジックで島をつなぐ。オフライン対応の毎日「橋をかけろ」パズル。`
- **Long Description:**
  ```text
  KAKÉ（カケ）は、推測に頼らず純粋な論理だけで解ける、落ち着いた「橋をかけろ（Hashiwokakero）」パズルです。完全オフラインでいつでも楽しめます。

  数字の書かれた島同士を、タテ・ヨコに1本または2本の橋でつなぎましょう。すべての島の数字と橋の本数が一致し、橋が交差せず、全体がひとつのネットワークにつながればクリアです。

  完全論理検証済み — 運任せゼロ
  すべての盤面は出題前に論理ソルバーで検証されており、必ず筋道立てて解くことができます。迷ったときは「理由がわかるヒント」が、確定する理由（残り容量の一致、孤立回避、連結維持など）を丁寧に案内します。

  デイリーパズルと月間アーカイブ
  - 毎日届くオフライン対応のデイリー問題。過去のカレンダーからも振り返って挑戦できます。
  - 6×6の入門サイズから11×15の達人サイズまで、5段階の難易度を用意。

  集中できる和藍と磁器の意匠
  - 藍染めと白磁の盤面、目に優しいダークモード、温かみのある杉紙テーマの3種類。
  - ドラッグでもタップでも直感的に操作でき、ピンチ拡大やアンドゥ、連結ハイライトも快適。
  - アカウント登録不要、スタミナ制限なし、静かな木響クリック音付き。
  ```

---

### 2.5 Spanish (`es-ES` — Spain, US-ES, LATAM)
- **Title (27/30 chars):**
  `KAKÉ: Puentes Lógicos Hashi`
- **Short Description (78/80 chars):**
  `Une islas numeradas con lógica pura. Puzles Hashi sin adivinar y sin conexión.`
- **Long Description:**
  ```text
  KAKÉ es un puzle sereno de Hashiwokakero (Puentes Lógicos) jugable 100 % sin conexión, pensado para quienes disfrutan la deducción limpia sin adivinar.

  Conecta islas numeradas en horizontal o vertical con puentes simples o dobles hasta que cada isla alcance su número exacto y todas formen una sola red conectada, sin que ningún puente se cruce.

  100 % LÓGICA PURA — CERO ADIVINANZAS
  Cada tablero pasa antes por un verificador lógico que garantiza que puede resolverse paso a paso sin tanteos. Si te quedas atascado, la pista explicativa te enseña la regla exacta (vecino único, saturación, puente obligatorio o evitar grupos aislados) en lugar de darte una respuesta sin explicación.

  PUZLE DIARIO Y ARCHIVO MENSUAL
  - Un tablero diario determinista cada día, listo para jugar sin internet.
  - Sella tus días completados en el calendario mensual y mantén tu racha.
  - Cinco tamaños equilibrados: Zen (6×6), Calma (7×9), Oficio (9×11), Profundo (10×13) y Maestro (11×15).

  DISEÑO PARA CONCENTRARSE
  - Tres temas visuales: Porcelana Índigo, Puerto Oscuro (modo noche) y Cedro Soleado.
  - Arrastra o toca para tender puentes, acerca con dos dedos, deshaz sin límites y resalta grupos conectados.
  - Sin cuentas obligatorias, sin vidas ni esperas artificiales.
  ```

---

### 2.6 Arabic (`ar` — MENA & Global Arabic Speakers)
- **Title (24/30 chars):**
  `KAKÉ: جسور المنطق (هاشي)`
- **Short Description (71/80 chars):**
  `اربط الجزر بالمنطق الخالص دون تخمين. ألغاز هاشي يومية تعمل بدون إنترنت.`
- **Long Description:**
  ```text
  تطبيق KAKÉ هو لعبة ألغاز «جسور المنطق» (هاشي / Hashiwokakero) الهادئة التي تعمل بالكامل بدون إنترنت، ومصمّمة لعشاق التفكير المنطقي الصافي بعيداً عن الحظ والتخمين.

  اربط الجزر المرقّمة أفقياً وعمودياً بجسر واحد أو جسرين متوازيين، حتى يطابق عدد الجسور رقم كل جزيرة وتتصل جميع الجزر في شبكة واحدة متكاملة دون أي تقاطع بين الجسور.

  ألغاز منطقية 100% — بدون أي تخمين
  يخضع كل لغز لفحص صارم بواسطة محرك الاستنتاج المنطقي قبل عرضه، لضمان إمكانية حله خطوة بخطوة بالمنطق وحده. وعند طلب التلميح، يشرح لك التطبيق القاعدة المنطقية الدقيقة (الجار الوحيد، الإشباع الكامل، الجسر الإلزامي، أو منع عزل المجموعات) بدلاً من كشف الحل عشوائياً.

  اللغز اليومي والأرشيف الشهري
  - لغز يومي موحّد لكل تاريخ تقويمي يعمل 100% بدون اتصال بالإنترنت.
  - تابع سلسلتك اليومية واختم الأيام المكتملة في أرشيف التقويم الشهري.
  - خمس درجات صعوبة متوازنة: هادئ (6×6)، ساكن (7×9)، متقن (9×11)، عميق (10×13)، وخبير (11×15).

  تجربة هادئة ومريحة للعين
  - ثلاثة مظاهر فنية: الخزف النيلي، الميناء الليلي (الوضع الداكن)، وورق الأرز الدافئ.
  - تحكم سلس بالسحب أو النقر، مع التكبير بالإصبعين، والتراجع غير المحدود، وإبراز الجزر المتصلة بالضغط المطوّل.
  - بدون إنشاء حساب، بدون عدّادات طاقة، وبدعم كامل للغة العربية من اليمين إلى اليسار.
  ```

---

## 3. قائمة نموذج أمان البيانات (Google Play Data Safety Checklist)

أجب بالضبط كما يلي في **Play Console → App content → Data safety** (هذه الإجابات صادقة 100% وتطابق حزم `play-services-ads:23.6.0` و`billing-ktx:7.1.1` و`user-messaging-platform:3.1.0` مع عدم وجود أي خادم خاص بالتطبيق):

| السؤال في Play Console | الإجابة الصحيحة | السبب الفني |
|---|---|---|
| Does your app collect or share any of the required user data types? | **Yes** | بسبب حزمة Google AdMob وPlay Billing (حتى لو كان تطبيقنا نفسه لا يجمع شيئاً) |
| Is all of the user data collected by your app encrypted in transit? | **Yes** | تم فرض `android:usesCleartextTraffic="false"` وجميع اتصالات Google HTTPS |
| Do you provide a way for users to request that their data is deleted? (Account deletion) | **No** (لا يوجد إنشاء حسابات أصلاً في التطبيق) | التطبيق بلا حسابات مستخدمين؛ لا تختَر أن التطبيق يدعم إنشاء حسابات |
| **Data Type 1: Location → Approximate location** | **Collected: Yes / Shared: Yes** — Purposes: **Advertising or marketing, Analytics, Fraud prevention & compliance** — Optional: No (part of AdMob) | Google AdMob يشتق الموقع التقريبي من عنوان IP لعرض إعلانات ملائمة وللامتثال الجغرافي لـ GDPR |
| **Data Type 2: Financial info → Purchase history** | **Collected: Yes / Shared: No** — Purposes: **App functionality** | Google Play Billing يتحقق من شراء `remove_ads_forever` واستعادته |
| **Data Type 3: App activity → App interactions** | **Collected: Yes / Shared: Yes** — Purposes: **Advertising or marketing, Analytics** | تقارير انطباعات ونقرات الإعلانات داخل Google Mobile Ads SDK |
| **Data Type 4: App info and performance → Crash logs & Diagnostics** | **Collected: Yes / Shared: No** — Purposes: **Analytics, Advertising or marketing** | تشخيصات أداء SDK الخاصة بـ AdMob وPlay Services |
| **Data Type 5: Device or other IDs** | **Collected: Yes / Shared: Yes** — Purposes: **Advertising or marketing, Fraud prevention & compliance** | معرّف إعلانات أندرويد (`AD_ID`) عند موافقة المستخدم عبر UMP |
| **هل التطبيق يجمع أي بيانات شخصية (الاسم، البريد، الهاتف، الصور، الموقع الدقيق، جهات الاتصال)؟** | **No** للجميع | التطبيق لا يطلب أي صلاحية حساسة ولا يحتوي على نماذج تسجيل |

### إقرار معرّف الإعلانات (Advertising ID Declaration)
في **Play Console → App content → Advertising ID**:
- Does your app use advertising ID? → **Yes**
- Why does your app use advertising ID? → اختر **Advertising or marketing** و**Fraud prevention, security, and compliance**.

---

## 4. التصنيف العمري والفئة المستهدفة والإعلانات (Content Rating, Target Audience & Ads)

### 4.1 الفئة المستهدفة (Target Audience & Content) — **مهم جداً لحماية الـ eCPM وقانون COPPA!**
في **Play Console → App content → Target audience and content**:
- **Target age groups:** اختر **`13-15`, `16-17`, `18 and over`** فقط (أو `18 and over` / `13+`).
- **تحذير حاسم:** **لا تختَر أبداً** أي فئة تحت 13 عاماً (`5 and under`, `6-8`, `9-12`)!
  - **لماذا؟** اختيار فئة تحت 13 يُلزمك ببرنامج **Designed for Families**، مما يفرض قيود COPPA الصارمة ويمنع الإعلانات المخصصة ويخفض الـ eCPM بنسبة 50%–70% وقد يسبب رفضاً فورياً إذا عُرض إعلان غير مخصص للأطفال. تصميم KAKÉ الهادئ البسيط (Porcelain & Indigo بدون شخصيات كرتونية) مخصّص بوضوح للبالغين والمراهقين (13+)، وهذا متطابق تماماً مع `.setTagForUnderAgeOfConsent(false)` في الكود.
- **Could your store listing unintentionally appeal to children?** → **No** (تصميم هندسي جاد، خالٍ من الشخصيات الكرتونية أو الرسوم الموجهة للأطفال).

### 4.2 التصنيف العمري (IARC Content Rating)
في **Play Console → App content → Content rating → Start questionnaire**:
- Category: **All other app types** (أو **Game** — اختر **Game** لأن KAKÉ لعبة ألغاز في تصنيف `Puzzle`).
- جميع أسئلة العنف، الخوف، المحتوى الجنسي، الألفاظ النابية، المخدرات، المقامرة، تفاعل المستخدمين عبر الإنترنت، مشاركة الموقع، ومشتريات السلع الرقمية العشوائية (Loot boxes): **No**.
- سؤال **Does the app contain digital purchases?**: **Yes** (شراء واحد واضح لـ `remove_ads_forever` بدون أي عشوائية).
- **النتيجة المتوقعة:** `ESRB Everyone (E)`, `PEGI 3`, `USK 0`, `IARC 3+` (مقبول عالمياً في كل المتاجر).

### 4.3 إقرار الإعلانات (Ads Declaration)
في **Play Console → App content → Ads**:
- **Yes, my app contains ads.** (سيظهر وسام "Contains ads" بشفافية كاملة على صفحة المتجر).

### 4.4 إقرارات أخرى سريعة
- **News apps / COVID-19 / Financial features / Health / Government apps:** اختر **No** للجميع.
- **Category & Tags:** `Games → Puzzle` + Tags: `Logic`, `Offline`, `Single player`, `Minimalist`, `Casual`.

---

## 5. خطة الاختبار المغلق لحسابات الأفراد (12 Testers / 14 Days Playbook)

تفرض Google على حسابات المطورين الشخصية الجديدة تشغيل اختبار مغلق يضم **12 مختبراً على الأقل مشتركين بشكل متواصل لمدة 14 يوماً** قبل فتح زر الإنتاج (Production). لتجاوزها بنجاح من المحاولة الأولى دون رفض:

### الخطوة 1: تجهيز مسار الاختبار المغلق (Closed Testing Track)
1. في **Play Console → Testing → Closed testing → Create track** (سمّه مثلاً `Beta Launch`).
2. ارفع ملف `.aab` الموقّع (تأكّد أنه يستخدم معرّفات اختبار AdMob أو أضف أجهزة المختبرين كـ Test Devices في AdMob!).
3. **نصيحة احترافية:** استخدم **Google Group** بدلاً من إدخال الإيميلات واحداً تلو الآخر (أنشئ مجموعة في `groups.google.com` واجعل الانضمام متاحاً عبر الرابط، ثم أضف بريد المجموعة في قائمة المختبرين داخل Play Console).

### الخطوة 2: تجنيد 16–20 مختبراً (لا تكتفِ بـ 12!)
- إذا انسحب مختبر واحد في اليوم الـ 11 ونزل العدد إلى 11، قد يضيع عليك العداد! استهدف **16–18 مختبراً حقيقياً** (أصدقاء، زملاء، مجتمعات مطوري أندرويد مثل `r/AndroidClosedTesting`).
- يجب على كل مختبر:
  1. فتح رابط الانضمام (Web Opt-in URL) والضغط على **Become a tester**.
  2. تنزيل التطبيق فعلياً من رابط Google Play (وليس إرسال APK على واتساب!).
  3. فتح التطبيق ولعب لغز أو لغزين على الأقل، وإبقائه مثبّتاً طوال الـ 14 يوماً.

### الخطوة 3: نشاط حقيقي وتحديث واحد خلال الـ 14 يوماً
- يرفض مراجعو Google أحياناً طلبات الإنتاج إذا كانت الإحصائيات تُظهر تثبيتاً في اليوم الأول فقط دون تفاعل.
- في اليوم 5–8، اجمع ملاحظات بسيطة من المختبرين (مثل وضوح زر التلميح أو صوت النقر)، ارفع إصداراً محسّناً (`versionCode = 2`, `versionName = "1.0.1"`) إلى نفس المسار المغلق، وأبلغ المختبرين بالتحديث.

### الخطوة 4: تعبئة نموذج طلب الوصول للإنتاج (Apply for Production Access)
بعد إتمام 14 يوماً متواصلة بـ ≥ 12 مختبراً:
- اشرح بوضوح وصدق: كيف جمعت المختبرين، ما الملاحظات التي تلقيتها (مثلاً تحسين وضوح التلميحات ومعدل ظهور الإعلانات وسلاسة الـ RTL)، وما التعديلات التي نفّذتها في `1.0.1`، وكيف تأكدت من استقرار التطبيق (`0% crash rate` + 100% اختبارات آلية).

---

## 6. إعداد Google AdMob وUMP والوساطة الإعلانية (AdMob & Bidding Mediation)

### 6.1 إنشاء وحدات الإعلان في Google AdMob
1. أنشئ تطبيق Android جديد في [AdMob Console](https://admob.google.com/) باسم `KAKÉ`.
2. أنشئ 3 وحدات إعلانية فقط (مطابقة 100% لكود التطبيق):
   - **Banner:** `Kake_Home_Adaptive_Banner`
   - **Interstitial:** `Kake_PostVictory_Interstitial` (من إعدادات AdMob نفسها يمكنك أيضاً ضبط Frequency Cap إضافي كطبقة أمان ثانية بجانب حاجز الـ 4 دقائق المدمج في الكود!)
   - **Rewarded:** `Kake_Hint_And_Theme_Rewarded`
3. **استبدال المعرّفات قبل إصدار الإنتاج (Production):**
   - في `app/src/main/AndroidManifest.xml`: استبدل `ca-app-pub-3940256099942544~3347511713` بـ **AdMob App ID** الحقيقي.
   - في `app/src/main/java/com/kakeatelier/bridges/monetization/AdConfig.kt`: استبدل `PROD_BANNER_ID` و`PROD_INTERSTITIAL_ID` و`PROD_REWARDED_ID` بمعرّفاتك الحقيقية.
   - **لا تغيّر أبداً `TEST_*_ID`!** سيبقى بناء `Debug` يستخدم إعلانات الاختبار تلقائياً بفضل `BuildConfig.DEBUG` مما يحمي حسابك من حظر النقرات غير الصالحة (Invalid Traffic).

### 6.2 تفعيل رسائل موافقة الخصوصية (UMP — GDPR + US State Privacy)
كود `ConsentAndAdsManager.kt` مدمج بالكامل مع `UserMessagingPlatform` 3.1.0، لكن لكي يظهر نموذج الموافقة فعلياً للمستخدمين في أوروبا وبريطانيا وأمريكا يجب تفعيل الرسائل من لوحة AdMob:
1. افتح **AdMob → Privacy & messaging**.
2. فعّل **European regulations (GDPR)** → اختر تطبيق `KAKÉ` → أضف رابط سياسة الخصوصية (`https://<username>.github.io/kake-bridges/privacy.html`) → اختر **Consent + Manage options** (ويمكنك إضافة خيار Do not consent لامتثال أوروبي كامل) → **Publish**.
3. فعّل **US state regulations** → اختر تطبيق `KAKÉ` → اربط نفس رابط سياسة الخصوصية → **Publish**.
4. سيعرض التطبيق تلقائياً زر **Privacy options** داخل شاشة الإعدادات (`SettingsSheet`) للمستخدمين المشمولين بهذه القوانين.

### 6.3 رفع الأرباح عبر الوساطة (AdMob Open Bidding: AppLovin & Mintegral)
بمجرد وصول تطبيقك إلى ~500+ مستخدم نشط يومياً (DAU)، فعّل الوساطة دون أي خادم إضافي:
1. من **AdMob → Mediation → Create mediation group** (مجموعة لكل نوع إعلان: Banner / Interstitial / Rewarded).
2. أضف شركاء **Bidding** (مزاد لحظي بلا شلالات معقّدة):
   - **AppLovin (Bidding)** — قوي جداً في أمريكا وأوروبا (Tier-1).
   - **Mintegral (Bidding)** — ممتاز لرفع نسبة الامتلاء (Fill Rate) في آسيا وأوروبا والعالم.
   - (اختياري لاحقاً: **Liftoff Monetize / Vungle** و**Meta Audience Network**).
3. أضف تبعيات الـ Adapter الرسمية فقط في `app/build.gradle.kts` وحدّث ملف `app-ads.txt` بأسطر كل شريك، ثم أضف الشركاء في إقرار **Data Safety** ومجموعة شركاء الإعلان في **AdMob Privacy & messaging**.

### 6.4 إعداد منتج إزالة الإعلانات في Play Console
في **Play Console → Monetize with Play → Products → In-app products → Create product**:
- **Product ID (يجب أن يطابق `AdConfig.PRODUCT_REMOVE_ADS` حرفياً):** `remove_ads_forever`
- **Name:** `Remove Ads Forever`
- **Description:** `Permanently removes banner and post-game interstitial ads across all devices.`
- **Default price:** `$2.99` (السعر المثالي لألعاب الألغاز الهادئة؛ يُترجم تلقائياً لجميع العملات ويعرضه `BillingManager.getRemoveAdsPrice()` بالعملة المحلية).
- **Status:** **Activate**.

---

## 7. توقيع الإصدار وبناء حزمة `.aab` (Keytool, Signing & Upload Checklist)

### 7.1 إنشاء مفتاح التوقيع الآمن (Upload Keystore) عبر PowerShell
> **تحذير أمني بالغ:** لا تضع ملف `.jks` أو كلمات المرور أبداً داخل مستودع Git! احفظ نسخة احتياطية مشفّرة منه في مكانين آمنين (مثلاً مدير كلمات مرور + قرص خارجي).

```powershell
# شغّل الأمر خارج مجلد المستودع (مثلاً في مجلد آمن على جهازك)
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
& "$env:JAVA_HOME\bin\keytool.exe" -genkeypair `
  -v `
  -keystore "$HOME\kake-upload-key.jks" `
  -keyalg RSA `
  -keysize 2048 `
  -validity 10000 `
  -alias kake-upload
```

### 7.2 إعداد التوقيع النظيف في `app/build.gradle.kts` (باستخدام متغيرات بيئة)
عند الانتقال للتوقيع الإنتاجي، أضف كتلة `signingConfigs { create("release") { ... } }` التي تقرأ `KAKE_STORE_FILE`, `KAKE_STORE_PASSWORD`, `KAKE_KEY_ALIAS`, `KAKE_KEY_PASSWORD` من متغيرات البيئة (وليس كنصوص ثابتة في الكود!).

### 7.3 بناء حزمة Google Play (`.aab`) والتحقق منها
```powershell
powershell -ExecutionPolicy Bypass -File ".\scripts\run-gradle.ps1" clean testDebugUnitTest lintDebug bundleRelease
```
- **مسار حزمة الرفع:** `app/build/outputs/bundle/release/app-release.aab`
- **ملف خريطة R8 لتشخيص الأعطال (مهم جداً):** `app/build/outputs/mapping/release/mapping.txt`
  ارفع ملف `mapping.txt` (أو دعه يُدمج تلقائياً داخل `.aab`) في **Play Console → App bundle explorer → Downloads → ReTrace mapping file** لتظهر لك تقارير Android Vitals واضحة تماماً.
- فعّل **Play App Signing** (الافتراضي والموصى به في Google Play) حتى تدير Google مفتاح التوزيع وتستطيع إعادة تعيين مفتاح الرفع لو فُقد.

---

## 8. تقويم الصيانة السنوي (ساعة واحدة فقط سنوياً!)

للحفاظ على التطبيق حياً ومربحاً على Google Play لأعوام طويلة بأقل جهد ممكن:

| الموعد السنوي | المهمة (الوقت المقدّر: 60 دقيقة إجمالاً) |
|---|---|
| **الأسبوع الأول من أغسطس (كل عام)** | **تحديث `compileSdk` و`targetSdk`** لآخر إصدار Android مطلوب من Google Play (الموعد النهائي السنوي لـ Google Play هو **31 أغسطس** كل سنة). |
| **أغسطس (15 دقيقة)** | تحديث إصدارات حزم Google الثلاث فقط (`play-services-ads`, `user-messaging-platform`, `billing-ktx`) إلى أحدث إصدار مستقر. |
| **أغسطس (15 دقيقة)** | تشغيل `testDebugUnitTest`, `lintDebug`, و`bundleRelease`، وزيادة `versionCode` بمقدار `+1`، ورفع التحديث إلى Play Console. |
| **أغسطس (10 دقائق)** | مراجعة **Play Console → Policy status** و**Android Vitals** (التأكد من `Crash rate < 0.5%` و`ANR rate < 0.2%`) والتحقق من حالة `app-ads.txt` في AdMob. |
| **ربع سنوي (5 دقائق)** | فحص سريع للـ eCPM ومعدل الاستبقاء في AdMob Console دون الحاجة لأي تعديل في الكود. |
