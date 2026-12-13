# Aether

<div dir="rtl">

اپ اندروید نیتیو (Kotlin + Compose Material 3 Expressive) برای هسته‌ی **[aether](https://github.com/CluvexStudio/Aether)** — کلاینت متن‌باز دور زدن سانسور. این پروژه هسته‌ی aether را داخل APK باندل می‌کند و همه‌ی قابلیت‌های آن را با یک رابط کاربری فارسی/عربی/انگلیسی، حالت VPN کامل سیستم و حالت SOCKS ارائه می‌دهد. نام برند «Aether» تحت هیچ شرطی ترجمه نمی‌شود.

</div>

## امکانات

- **دو حالت ترافیک:** VPN کامل دستگاه (VpnService + tun2socks با hev-socks5-tunnel) و پروکسی SOCKS5 محلی
- **هر شش روش انتقال هسته:** MASQUE، WireGuard، gool، gool-classic (WiW)، MiM و Tor
- **مدیریت پروفایل‌ها:** چند کانفیگ با علاقه‌مندی، QR Code (ساخت و اسکن با دوربین)، کلیپ‌بورد و فایل
- **اسکن endpoint:** انتخاب حالت اسکن (turbo/balanced/thorough/stealth/ironclad) با نمایش فاز پیشرفت
- **انتخاب endpoint:** اسکنر تأخیر IP/CIDR داخل ویرایشگر پروفایل (۲۵۶ پروب موازی TCP با پیشرفت زنده) به‌همراه ۱۶ پیشنهاد SNI منتخب روی لبه‌ی Cloudflare
- **کشور خروجی:** انتخابگر کشور با جستجو و پرچم‌های SVG واقعی (بدون ایموجی) به‌علاوه‌ی گزینه‌ی NAT64 کشور برای gool
- **آمار:** نمودار سرعت زنده، حجم جلسه، تاریخچه روزانه و مصرف تفکیکی هر اپلیکیشن
- **تونل‌زنی تفکیکی (Split Tunneling):** لیست سیاه / لیست سفید روی اپ‌های نصب‌شده
- **اشتراک‌گذاری هات‌اسپات گوشی به گوشی:** سرو دادن SOCKS5 روی شبکه با نمایش آدرس، QR و راهنمای اتصال برای اندروید/iOS/کامپیوتر
- **گزارش‌ها:** بافر لاگ هسته با فیلتر، دنبال‌کردن خودکار، کپی و اشتراک‌گذاری
- **ظاهر:** Material 3 Expressive، تم روشن/تیره/سیاه AMOLED، رنگ داینامیک متریال یو، پنج رنگ اکسنت، فونت وزیرمتن
- **زبان:** فارسی، عربی، انگلیسی و پیروی از سیستم + RTL کامل (نام برند «Aether» ترجمه نمی‌شود)
- **اتوماسیون:** کاشی Quick Settings، اتصال هنگام بوت، اتصال مجدد خودکار با backoff، برودکست Tasker
- **بقیه:** قفل بیومتریک اپ، حباب شناور سرعت، بکاپ/بازیابی کامل، بررسی نسخه جدید هسته، بازنشانی ثبت‌نام WARP

## پیش‌نیازهای ساخت

| ابزار | نسخه |
| --- | --- |
| Android Studio | آخرین نسخه‌ی پایدار (پشتیبانی AGP 9.5، ۲۰۲۶) |
| JDK | ۲۱+ (همراه Android Studio موجود است) |
| Android SDK | Platform 37 |
| فضای دیسک | حدود ۶ گیگ برای SDK و Gradle |

## ساخت قدم‌به‌قدم

<div dir="rtl">

۱. **Android Studio را نصب کنید** — از [developer.android.com/studio](https://developer.android.com/studio). هنگام نصب، Android SDK و ابزارهای خط فرمان را هم نصب کنید.

۲. **پروژه را باز کنید** — `File > Open` و پوشه‌ی `AetherGUI` را انتخاب کنید. پنجره‌ی Trust Project را تایید کنید.

۳. **صبر کنید تا Gradle Sync تمام شود** — بار اول چند دقیقه طول می‌کشد چون همه‌ی وابستگی‌ها را دانلود می‌کند. اگر خطای Gradle دیدید، مطمئن شوید اینترنت دارید و در `Settings > Build Tools > Gradle` گزینه‌ی «Use Gradle from: wrapper» فعال باشد.

۴. **بیلد بگیرید:**
   - از منو: `Build > Build App Bundle(s) / APK(s) > Build APK(s)`
   - یا از ترمینال: `./gradlew assembleDebug`

۵. **APK آماده است** در مسیر:
   ```
   app/build/outputs/apk/debug/app-debug.apk
   ```
   لینک «locate» در حباب اعلان Android Studio مسیر را باز می‌کند.

۶. **روی گوشی نصب کنید** — فایل APK را کپی و نصب کنید، یا با فعال بودن USB Debugging دکمه‌ی Run بزنید.

۷. **برای انتشار:** در `Build > Generate Signed App Bundle / APK` یک keystore بسازید و نسخه‌ی release امضاشده بگیرید (`./gradlew assembleRelease` با تنظیم signingConfig).

</div>

## ساخت و انتشار خودکار (GitHub Actions)

<div dir="rtl">

این مخزن یک workflow آماده دارد (`.github/workflows/android.yml`) که روی سرورهای گیت‌هاب بیلد می‌گیرد — یعنی بدون نصب Android Studio هم می‌توان APK ساخت:

- **بیلد دستی:** تب Actions ← «Android build» ← Run workflow ← انتخاب release یا debug؛ خروجی به‌صورت Artifact قابل دانلود است.
- **انتشار نسخه:** تگ بزنید (مثلاً `git tag v1.0.0 && git push origin v1.0.0`) — بیلد release امضاشده ساخته و به‌همراه فایل `SHA256SUMS.txt` در صفحه‌ی Releases منتشر می‌شود.

امضای release با این چهار Repository secret انجام می‌شود (مسیر: Settings ← Secrets and variables ← Actions):

| Secret | مقدار |
| --- | --- |
| `KEYSTORE_BASE64` | محتوای base64 فایل keystore در یک خط |
| `KEYSTORE_PASSWORD` | رمز keystore |
| `KEY_ALIAS` | `aethergui` |
| `KEY_PASSWORD` | رمز کلید (برای PKCS12 همان رمز keystore) |

اگر این secretها تنظیم نشده باشند، بیلد دستی release به‌صورت «امضانشده» ساخته می‌شود و تگ‌ها با خطا متوقف می‌شوند. **فایل keystore و رمزهایش را جایی امن بکاپ کنید — به‌روزرسانی‌های بعدی فقط با همین امضا نصب می‌شوند.**

</div>

## استفاده

1. اولین اجرا: زبان و تم را از تنظیمات انتخاب کنید و در تب کانفیگ‌ها یک پروفایل بسازید (یا با QR از گوشی دیگر وارد کنید).
2. اتصال: دکمه‌ی بزرگ خانه — بار اول Android مجوز VPN می‌خواهد؛ یک بار تایید کنید.
3. حالت VPN کل ترافیک را می‌پوشاند؛ حالت SOCKS روی `127.0.0.1:1819` سرو می‌شود.
4. اشتراک با گوشی دیگر: در تنظیمات، بخش «اشتراک‌گذاری هات‌اسپات»، سرو دادن روی شبکه را روشن کنید؛ در گوشی دوم پروکسی SOCKS5 روی آدرس نمایش‌داده‌شده تنظیم کنید (یا QR را اسکن کنید).
5. آپدیت هسته: هسته داخل APK است؛ با نسخه جدید aether، باینری‌ها را در `app/src/main/jniLibs/*/libaether.so` جایگزین و مقدار `AETHER_CORE_VERSION` را در `app/build.gradle.kts` به‌روز کنید، سپس اپ را دوباره بسازید.

## ساختار پروژه

```
AetherGUI/
├── app/src/main/
│   ├── AndroidManifest.xml
│   ├── jniLibs/                  ← هسته aether به‌صورت libaether.so برای ۳ معماری
│   │   ├── arm64-v8a/  armeabi-v7a/  x86_64/
│   ├── res/                      ← strings (fa/en)، تم، آیکون‌ها، فونت وزیرمتن
│   └── java/com/aethergui/app/
│       ├── core/                 ← مدل‌ها، args builder، اجرای هسته، watchdog، آمار
│       ├── service/              ← VpnService + tun2socks، سرویس SOCKS، Tile، حباب شناور
│       ├── ui/                   ← تم Expressive، موشن، کامپوننت‌ها، پنج صفحه اصلی
│       └── util/                 ← قالب‌بندی اعداد و ساخت QR
├── gradle/                       ← wrapper (Gradle 9.9.4)
└── app/build.gradle.kts          ← نسخه‌های پین‌شده وابستگی‌ها
```

## نکات فنی مهم

- **مسیر هویت WARP:** فایل‌های `aether.toml` / `aether-masque.toml` کنار `--config` نوشته می‌شوند؛ یعنی داخل حافظه‌ی اختصاصی اپ می‌مانند و با حذف اپ پاک می‌شوند. «بازنشانی ثبت‌نام» آن‌ها را حذف و دستگاه دوباره ثبت می‌کند (Cloudflare ثبت‌نام‌های مکرر را rate-limit می‌کند).
- **جلوگیری از حلقه‌ی ترافیک:** در حالت VPN، پکیج خود اپ با `addDisallowedApplication` از تونل خارج می‌شود تا سوکت‌های هسته مستقیم به اینترنت برسند.
- **tun2socks:** از کتابخانه‌ی `com.zaneschepke:hevtunnel` (پوشش hev-socks5-tunnel) استفاده می‌شود؛ یعنی بدون کامپایل NDK. پیکربندی TUN در `AetherVpnService.writeTunnelConfig` نوشته می‌شود.
- **Pt برای تور:** پوشه‌ی `pt/` ریلیز (lyrebird و psiphon-tunnel-core) باندل نشده است، چون اجرای باینری از حافظه‌ی قابل‌نوشتن در اندروید ۱۰+ مسدود است. حالت `--tor` داخل تونل بدون پل کار می‌کند؛ پل‌های تور در این GUI در دسترس نیستند.
- **امنیت SOCKS:** پروکسی aether احراز هویت ندارد؛ «سرو دادن روی شبکه» را فقط هنگام اشتراک‌گذاری روشن کنید.

## عیب‌یابی‌های رایج

| مشکل | راه‌حل |
| --- | --- |
| خطای `Unsupported class file major version` | JDK 17+ تنظیم کنید (Gradle JDK در تنظیمات Studio) |
| `Failed to find platform tools` | SDK Manager و Platform 37 را نصب کنید |
| بیلد روی ویندوز و مسیرهای طولانی | پروژه را در مسیر کوتاه مثل `C:\src\AetherGUI` قرار دهید |
| اتصال وصل می‌شود ولی اینترنت نیست | تب گزارش‌ها را ببینید؛ اغلب اسکن هنوز تمام نشده یا endpoint فیلتر شده — روش thorough یا SNI/peer دستی امتحان کنید |
| APK نصب نمی‌شود | نسخه معماری را چک کنید؛ APK این پروژه برای arm64-v8a، armeabi-v7a و x86_64 ساخته می‌شود |

## مجوزها

- هسته aether: AGPL-3.0 (باینری v2.5.0 باندل شده؛ متن مجوز در `app/src/main/assets/notices/`)
- این GUI: AGPL-3.0 — فایل `LICENSE`
- Vazirmatn: SIL OFL 1.1 · hev-socks5-tunnel / hevtunnel: MIT / Apache-2.0 · zxing: Apache-2.0
- الگوی طراحی از [material-3-expressive-skill](https://github.com/dinoy-raj/material-3-expressive-skill) (MIT)

<div dir="rtl">

ساخته‌شده برای اینترنت آزاد برای همه. :)

</div>
