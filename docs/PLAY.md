# Google Play submission (version 0.2.0)

Package `uz.oqkabutar.speech`. Facts checked on 2026-12-23. Play Console menus and limits change: where this file and
the Console disagree, the Console wins. `<...>` marks a value the owner fills in.

## 0. Before the first upload

| # | What | Why |
|---|---|---|
| 1 | Decide the app signing key (section 1) **before any release**, including test tracks | Kabutar trusts one certificate; the wrong choice cannot be repaired by the app |
| 2 | Put the voice file and `MODEL_CARD.txt` on the server (`MODELS.md`) | DONE: both URLs answer 200 with the right size (2026-12-23) |
| 3 | Publish the privacy policy (section 5) at a public URL | Required for every app. `oq-kabutar.uz/privacy` is Kabutar's policy, not this app's |
| 4 | Test the release build on an Android 15 or 16 phone (section 7) | Not tested on any device |
| 5 | Keep the GitHub repository public and publish the `v0.2.0` release | GPL-3.0 source for what Play distributes (the AAB and the APK are one build) |

## 1. App signing decision

Kabutar accepts the speech app only if its **current signing certificate** has this SHA-256
(`SPEECH_CERTS` in Kabutar's `frontend/tool/native/KabutarSpeech.kt.tmpl`):

    8C:E9:81:CC:85:FC:87:62:D3:56:01:46:6E:CB:A5:45:4F:78:5F:AF:97:3D:D6:1E:AC:26:02:E5:04:07:E8:4D

By default Play creates its own signing keys for a new app. Kabutar would then refuse the Play-installed speech app
(silently: it falls back to plain voice recording).

### Option A (recommended): give Play our release key as the app signing key
Console: the app's signing page (*Play app signing* > *Change key*) > *provide a copy of your own key*. Follow the
on-screen steps: download Google's encryption public key, run the PEPK tool on the release keystore **on your own
computer** (not in CI, and do not copy the keystore elsewhere), upload the resulting file.

- Must be done before a release is rolled out in open testing or production. Do it before the very first upload, so
  no test device ever gets a differently signed build.
- Site APK and Play build then have the same signer: users can move between them without uninstalling, and Kabutar
  needs no change.
- CI signs the AAB with the same key, so it is also the upload key. Google recommends a separate upload key; that
  would need a second set of secrets in the `release` environment and a workflow change. Not done.
- Cost: Google holds a copy of the private key.
- **Check the post-quantum (hybrid) signing setting.** New apps are enrolled in "quantum-ready, hybrid signing" by
  default, with extra Google-generated keys. The help page does not say what happens to it when you provide your own
  key. Do not accept a setup that lists certificates other than ours; if the Console shows more than one, treat it as
  Option B for those certificates. After the first internal-test install, verify on the phone:
  `adb shell pm path uz.oqkabutar.speech`, pull `base.apk`, `apksigner verify --print-certs base.apk`
  (ideally on Android 17 too, where hybrid signatures are used).

### Option B: let Google create the key and add Play's certificates to Kabutar
- Take the certificate(s) from the Console **and** from an APK installed from Play, add all of them to `SPEECH_CERTS`,
  and release a new Kabutar (site and Play). Users of older Kabutar versions get no speech features with the Play
  build of this app.
- Site APK and Play build have different signers: switching between them needs uninstalling (models and the voice are
  downloaded again).
- If Android reports two current signers (hybrid signing), Kabutar's check rejects the app (`Signer.Multi`); Kabutar
  would need a code change, not only a longer list.

## 2. Store listing

Category: *Tools*. Contains ads: **No**. In-app purchases: **No**. Contact email: `<support email>`.
Website: `https://oq-kabutar.uz/ovoz-matn`. The title contains the `⇄` symbol; if the Console rejects it, use
"Ovoz va Matn".

Whether the Console offers Uzbek as a listing language was not confirmed. If it does not, keep the Uzbek text for the
website and use en-US as the default listing with ru-RU as a translation.

### en-US
Title (max 30):

    Voice ⇄ Text: Uzbek Dictation

Short description (max 80):

    On-device dictation and voice keyboard: Uzbek, Russian, English. No ads.

Full description (max 4000):

    Voice ⇄ Text turns your speech into text on the phone itself. Your voice and text are not sent to any server.

    What you can do
    • Dictate and watch the text appear as you speak, at the cursor. Fix mistakes with your keyboard, or select a word and say it again.
    • Speak Uzbek, Russian or English. The language is checked again after every pause.
    • Other languages: open "Language models", download the model you need and choose the language. Reading aloud is Uzbek only.
    • Write Uzbek in Latin, the new Latin alphabet (2027 plan) or Cyrillic.
    • Use the voice keyboard to dictate into other apps. A "Keyboard" button brings your usual keyboard back. It does not record in password fields.
    • Have Uzbek text read aloud: type or paste it and press play.
    • Use voice input inside the Kabutar messenger.

    Privacy
    • Speech recognition and read-aloud run on your device.
    • No account, no ads, no analytics.
    • The internet is used to download language models and the voice. After that the app works offline.
    • The microphone is used only while you record.

    Good to know
    • On first open the app downloads Uzbek (speech and voice, about 98 MB) by itself; you can cancel it. Other languages are separate downloads of about 30 to 40 MB each, from the developer of the speech engine on GitHub.
    • Needs a 64-bit ARM phone with Android 7.0 or newer.
    • Recognition makes mistakes, especially with noise. Check important text.

    Free software under GPL-3.0. Source code: https://github.com/abdulbasir-ibn-abdullah/kabutar-ovoz

### ru-RU
Title:

    Голос ⇄ Текст: диктовка

Short description:

    Диктовка и голосовая клавиатура на телефоне: узбекский, русский, английский.

Full description:

    «Голос ⇄ Текст» превращает речь в текст прямо на телефоне. Ваш голос и текст не отправляются на серверы.

    Возможности
    • Диктуйте — текст появляется на месте курсора, пока вы говорите. Ошибки можно исправить клавиатурой или выделить слово и сказать его ещё раз.
    • Узбекский, русский и английский. Язык заново определяется после каждой паузы.
    • Узбекский текст латиницей, новой латиницей (план 2027 года) или кириллицей.
    • Голосовая клавиатура для диктовки в других приложениях. Кнопка «Клавиатура» возвращает обычную. В полях паролей запись не ведётся.
    • Чтение узбекского текста вслух: введите или вставьте текст и нажмите воспроизведение.
    • Голосовой ввод в мессенджере Kabutar.

    Конфиденциальность
    • Распознавание и озвучивание работают на устройстве.
    • Без аккаунта, рекламы и аналитики.
    • Интернет нужен для загрузки языковых моделей и голоса. Потом приложение работает без сети.
    • Микрофон используется только во время записи.

    Полезно знать
    • При первом запуске загрузите языковую модель (примерно 33–39 МБ каждая). Узбекский голос для чтения вслух загружается отдельно, около 58 МБ.
    • Нужен 64-битный ARM-телефон с Android 7.0 или новее.
    • Распознавание может ошибаться, особенно при шуме. Проверяйте важный текст.

    Свободная программа под лицензией GPL-3.0. Исходный код: https://github.com/abdulbasir-ibn-abdullah/kabutar-ovoz

### uz
Title:

    Ovoz ⇄ Matn: ovoz bilan yozish

Short description:

    Telefonning o‘zida diktovka va ovozli klaviatura: o‘zbek, rus, ingliz tillari.

Full description:

    «Ovoz ⇄ Matn» nutqingizni telefonning o‘zida matnga aylantiradi. Ovozingiz va matningiz hech qaysi serverga yuborilmaydi.

    Imkoniyatlar
    • Gapiring — matn kursor turgan joyga darhol yozilib boradi. Xatoni klaviaturada tuzating yoki so‘zni belgilab qayta ayting.
    • O‘zbek, rus va ingliz tillari. Har pauzadan keyin til qayta aniqlanadi.
    • Boshqa tillar: «Til modellari» oynasida kerakli modelni yuklab oling va tilni tanlang. Ovozda o‘qish faqat o‘zbekcha.
    • O‘zbekcha matn lotin, yangi lotin (2027-yil rejasi) yoki kirill yozuvida.
    • Ovozli klaviatura orqali boshqa ilovalarga gapirib yozing. «Klaviatura» tugmasi odatdagi klaviaturangizni qaytaradi. Parol maydonida yozib olinmaydi.
    • O‘zbekcha matnni ovozda o‘qib berish: matnni yozing yoki qo‘ying va tinglang.
    • Kabutar messenjerida ovoz bilan yozish.

    Maxfiylik
    • Nutqni tanish va o‘qib berish qurilmaning o‘zida ishlaydi.
    • Akkaunt, reklama va analitika yo‘q.
    • Internet til modellari va ovozni yuklab olish uchun kerak. Keyin ilova oflayn ishlaydi.
    • Mikrofon faqat yozib olish paytida ishlatiladi.

    Bilib qo‘ying
    • Birinchi ochilganda o‘zbekcha (nutq va ovoz, taxminan 98 MB) o‘zi yuklanadi, bekor qilish mumkin. Boshqa tillar alohida, har biri taxminan 30–40 MB, nutq dvigateli ishlab chiquvchisining GitHub’idan yuklanadi.
    • 64-bitli ARM protsessorli, Android 7.0 yoki yangiroq telefon kerak.
    • Tanishda xato bo‘lishi mumkin, ayniqsa shovqinda. Muhim matnni tekshiring.

    GPL-3.0 litsenziyali erkin dastur. Manba kodi: https://github.com/abdulbasir-ibn-abdullah/kabutar-ovoz

## 3. Release notes (max 500 per language)

```
<en-US>
• New: voice keyboard — dictate into any app.
• New: read Uzbek text aloud (the voice is a separate download).
• Fixed: the Kabutar messenger installed from Google Play can now use voice input.
</en-US>
<ru-RU>
• Новое: голосовая клавиатура — диктуйте в любом приложении.
• Новое: чтение узбекского текста вслух (голос загружается отдельно).
• Исправлено: мессенджер Kabutar из Google Play теперь может использовать голосовой ввод.
</ru-RU>
<uz>
• Yangi: ovozli klaviatura — istalgan ilovaga gapirib yozing.
• Yangi: o‘zbekcha matnni ovozda o‘qib berish (ovoz alohida yuklanadi).
• Tuzatildi: Google Play’dan o‘rnatilgan Kabutar endi ovoz bilan yozishdan foydalana oladi.
</uz>
```

## 4. App content forms

### Data safety
What the code does (checked in the source and the release build):

| Data | Where it goes |
|---|---|
| Microphone audio (app screen, keyboard) | RAM, processed on the device, not saved. (A debug-only WAV dump exists in `DebugWav`; it does nothing in release builds.) |
| Audio from Kabutar (AIDL `transcribe` / live stream) | Read on the device; only the recognised text is returned to Kabutar |
| Recognised and typed text | Shown in the app, inserted into the field you dictate into, or copied when you press Copy. Not stored by the app, not sent, not logged |
| Settings (language, script, microphone) | Local preferences; system backup is off (`allowBackup=false`) |
| Network | Only `ModelManager`: HTTPS GET of public files. Speech recognition models from `raw.githubusercontent.com/dkaraush/tinyasr` (pinned commit; if that fails, the Uzbek and English/Russian files from `oq-kabutar.uz/speech-models/`), the Uzbek voice from `oq-kabutar.uz/speech-models/`. No query parameters, identifiers or user content |
| Server side of those downloads | GitHub (models) and our web server (voice, fallback model downloads) see an IP address, time, file, and Android's default User-Agent (Android version, device model) |

Permissions: `RECORD_AUDIO`, `INTERNET` only. No analytics, ads or crash-reporting library (the app has no runtime
dependencies). ONNX Runtime 1.22.0 and `libkabutar_tts.so` import no socket functions. `libkabutar_speech.so` does:
they come from the Rust standard library linked into it; the TinyASR source at the pinned commit has no networking
calls (source search, not a traffic capture).

Answers:
- Does your app collect or share any of the required user data types? **No.**
- Data encrypted in transit, deletion requests: not asked when the answer is No.
- On-device hand-over of text to Kabutar or to the field being typed in happens on the user's own action, which Play
  excludes from "sharing".

Owner to confirm: "No" assumes the download from GitHub is a transfer the user expects for a feature of the app (GitHub handles it under its own privacy statement), and that our server log is used only to serve the files and for security, is deleted
after `<N days>`, and is never linked to users or used for statistics about people. If IP addresses or User-Agents are
analysed, the form must say so. Kabutar's own Data safety form covers what Kabutar does with the text.

### Microphone
No separate permissions declaration form for `RECORD_AUDIO` was found in the requirements; confirm on *App content*.
The system permission dialog is shown when the user first taps the microphone. If review asks, use:

    The microphone is the core function: speech-to-text dictation in the app, in its voice keyboard (input method) and
    for the Kabutar messenger. Audio is processed only on the device, only while the user is recording (visible button
    state), is not stored and is not transmitted. There is no background recording.

### Other forms
- App access: all functions are available without an account. Reviewer note: "On first open the app downloads
  the Uzbek models by itself (about 98 MB); wait for it, tap Speak and allow the microphone. Read aloud: tap Read text aloud.
  Keyboard: Settings > Voice keyboard."
- Ads: none. Government, financial, health, news: no. Content rating: utility, no user-generated content shared by
  the app. Target audience: 13 and over (selecting children adds the Families requirements).
- Foreground services: none declared.

## 5. Privacy policy (draft, publish at `<public URL>`)

    Privacy policy — Voice ⇄ Text (Ovoz ⇄ Matn), package uz.oqkabutar.speech
    Developer: <developer name>. Contact: <support email>. Effective: <date>.

    Voice ⇄ Text recognises speech and reads text aloud on your device.

    Microphone and audio. The microphone is used only while you record. Audio is processed on your device, is not
    saved by the app and is not sent to us or anyone else.

    Text. Recognised, typed and pasted text stays on your device. It goes where you put it: the field you dictate
    into, the clipboard when you press Copy, or the Kabutar messenger when you use voice input there. What those apps
    do with it is covered by their own policies.

    Data we collect. The app has no accounts, ads, analytics or tracking and sends us no personal data.

    Downloads. When you open the app, it downloads the missing Uzbek language model and voice over HTTPS by itself
    (you can cancel); other languages only when you choose them. Speech recognition models come directly from the
    TinyASR developer's repository on GitHub (raw.githubusercontent.com): GitHub sees your IP address, the time, the
    file and your Android version and device model, and handles them under GitHub's privacy statement. If GitHub
    cannot be reached, the Uzbek and English/Russian models come from oq-kabutar.uz. The Uzbek voice always comes from
    oq-kabutar.uz: like any web server, ours records the same data. Our logs are used only to deliver
    files and protect the server, and are deleted after <N days>.

    Stored on your device. Settings and downloaded models. Uninstalling the app or clearing its data removes them;
    models can also be deleted in the app.

    Children. The app is not directed at children under 13.

    Changes. Updates to this policy are published on this page.

    ---

    Maxfiylik siyosati — Ovoz ⇄ Matn (uz.oqkabutar.speech)
    Dasturchi: <ism>. Aloqa: <email>. Kuchga kirgan sana: <sana>.

    Mikrofon va ovoz. Mikrofon faqat yozib olish paytida ishlatiladi. Ovoz qurilmangizda qayta ishlanadi, ilova uni
    saqlamaydi va hech kimga yubormaydi.

    Matn. Tanilgan, yozilgan va qo‘yilgan matn qurilmangizda qoladi. U siz yuborgan joyga boradi: gapirib yozayotgan
    maydoningizga, «Nusxalash» bosilganda almashinuv buferiga yoki Kabutar’da ovoz bilan yozganingizda Kabutar’ga.

    Yig‘iladigan ma’lumot. Akkaunt, reklama, analitika va kuzatuv yo‘q; ilova bizga shaxsiy ma’lumot yubormaydi.

    Yuklab olish. Ilova ochilganda yetishmayotgan o‘zbekcha model va ovoz HTTPS orqali o‘zi yuklanadi (bekor qilish
    mumkin), boshqa tillar faqat siz tanlaganda. Nutqni tanish modellari to‘g‘ridan-to‘g‘ri TinyASR ishlab
    chiquvchisining GitHub’dagi repozitoriysidan (raw.githubusercontent.com) olinadi: GitHub IP manzilingiz, vaqt, fayl
    nomi, Android versiyasi va qurilma modelini ko‘radi va ularni o‘z maxfiylik siyosati bo‘yicha qayta ishlaydi.
    GitHub ishlamasa, o‘zbekcha va inglizcha/ruscha modellar oq-kabutar.uz’dan olinadi. O‘zbekcha ovoz doim
    oq-kabutar.uz’dan olinadi: har qanday veb-server kabi u ham shu ma’lumotlarni qayd etadi. Bizning
    jurnal faqat faylni yetkazish va serverni himoya qilish uchun ishlatiladi va <N kun>dan keyin o‘chiriladi.

    Qurilmada saqlanadi: sozlamalar va yuklangan modellar. Ilovani o‘chirsangiz ular ham o‘chadi.

## 6. Graphics

| Asset | Requirement | Status |
|---|---|---|
| App icon | 512×512, 32-bit PNG, ≤1 MB | to make (the launcher icon is a vector drawable) |
| Feature graphic | 1024×500, JPEG or 24-bit PNG without alpha | to make, required |
| Phone screenshots | at least 2 (4 or more recommended), 9:16 or 16:9, short side ≥1080 px, JPEG or 24-bit PNG | to take from a real device: main screen with dictated text, voice keyboard inside another app, read-aloud screen, language model dialog, keyboard setup |
| Tablet screenshots, video | optional | |

Provide screenshots per listing language if they show text (switch the app language in Settings).

## 7. Release steps

1. Merge to `main`, tag `v0.2.0`, approve the `release` environment. The draft release holds
   `kabutar-ovoz-0.2.0.apk` (website) and `kabutar-ovoz-0.2.0.aab` (Play), each with `.sha256`. versionCode is 200.
2. Console: create the app, then section 1 (signing), then upload the AAB to **Internal testing**.
3. Test on phones, at least one with Android 15 or 16: nothing hidden under the status bar, the action bar, the
   navigation bar or the on-screen keyboard on all three screens, in portrait and landscape; the voice keyboard's bottom
   row above the navigation bar; dictation, model download, read aloud; language switching; Kabutar (site and Play
   installs) connects.
4. Personal developer accounts created after 2023-11-13 must run a **closed test with at least 12 testers for 14
   days** before applying for production access. Check on the Console dashboard whether it applies to this account.
5. Read the pre-launch report, then promote to production. Publish the GitHub release (GPL source).

## Sources
- Target API level: https://developer.android.com/google/play/requirements/target-sdk
- AGP minimum per API level (36 needs AGP 8.9.1; we use 8.9.2): https://developer.android.com/build/releases/about-agp
- Play App Signing: https://support.google.com/googleplay/android-developer/answer/9842756
- Data safety: https://support.google.com/googleplay/android-developer/answer/10787469
- Closed testing: https://support.google.com/googleplay/android-developer/answer/14151465
- Preview assets: https://support.google.com/googleplay/android-developer/answer/9866151
