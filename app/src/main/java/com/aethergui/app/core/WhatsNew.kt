package com.aethergui.app.core

/**
 * What's New (priority 7): the release-notes data behind
 * `ui/screens/WhatsNewScreen.kt`.
 *
 * There was no what's-new surface in the app before this file. The data
 * lives here, trilingual (FA/EN/AR) in one place, so the screen is a pure
 * renderer and the "show once per version" decision is unit-testable.
 * Language purity rule: a [LocalizedText] always carries ALL THREE languages;
 * the UI picks exactly one from the active locale and never mixes them
 * (proper names / protocol names / version numbers excepted).
 *
 * Content honesty: the first entry is v1.2.7 (premium-details polish,
 * proven routes, tunnel leak guard, one-tap best connection with
 * auto-failover, leak shield, sanitized bug report, config health
 * score and this screen). The second entry is v1.2.6. Nothing here
 * claims a fix the code does not contain.
 *
 * Integration hooks (deliberately not wired here - shared files):
 *  - Show [WhatsNewScreen] once when [shouldShow] is true for the
 *    running versionName, then persist [CURRENT_KEY] as seen
 *    (SettingsStore field, e.g. `whatsNewSeenKey`).
 *  - A permanent entry point in Settings > About ("What's new" row)
 *    that opens the same screen with all entries.
 *  - On release of the unreleased round: set its [Entry.versionLabel]
 *    to the shipped version, `released = true`, bump [CURRENT_KEY].
 */
object WhatsNew {

    /** Bump when a new entry becomes the "show once" one. */
    const val CURRENT_KEY = "1.2.10"

    /** One text in all three app languages; the UI renders exactly one. */
    data class LocalizedText(val fa: String, val en: String, val ar: String) {
        /** [languageTag] is the active locale's language ("fa", "en", "ar"). */
        fun pick(languageTag: String): String = when {
            languageTag.equals("fa", ignoreCase = true) -> fa
            languageTag.equals("ar", ignoreCase = true) -> ar
            else -> en
        }
    }

    /** One change line: short title + one honest sentence of detail. */
    data class Item(
        val title: LocalizedText,
        val body: LocalizedText,
    )

    /** One release (or the unreleased round) worth of notes. */
    data class Entry(
        /** Stable id for seen-tracking; never reuse across releases. */
        val key: String,
        /** Display label, e.g. "1.2.6"; the unreleased round says so. */
        val versionLabel: LocalizedText,
        val released: Boolean,
        val headline: LocalizedText,
        val items: List<Item>,
    )

    val entries: List<Entry> = listOf(
        Entry(
            key = CURRENT_KEY,
            versionLabel = LocalizedText(fa = "نسخه‌ی ۱٫۲٫۱۰", en = "Version 1.2.10", ar = "الإصدار 1.2.10"),
            released = true,
            headline = LocalizedText(
                fa = "اتصال سریع و راحت، مثل قبل",
                en = "Fast, easy connect again",
                ar = "اتصال سريع وسهل من جديد",
            ),
            items = listOf(
                Item(
                    title = LocalizedText(
                        fa = "اثبات اتصال موازی و سبک شد",
                        en = "Connection proof is parallel and light",
                        ar = "إثبات الاتصال صار متوازياً وخفيفاً",
                    ),
                    body = LocalizedText(
                        fa = "بررسی ترافیک واقعی حالا موازی انجام می‌شود و «متصل» زودتر نشان داده می‌شود؛ بررسی UDP و تلگرام فقط مشورتی است و دیگر تونل سالم را قطع یا جابه‌جا نمی‌کند.",
                        en = "Real-traffic proof now races in parallel so Connected shows sooner; the UDP/Telegram check is advisory only and no longer kills or fails over a healthy tunnel.",
                        ar = "إثبات الحركة الحقيقية يعمل الآن بالتوازي ليظهر «متصل» أسرع؛ وفحص UDP وتيليغرام استشاري فقط ولا يقطع نفقاً سليماً بعد الآن.",
                    ),
                ),
            ),
        ),
        Entry(
            key = "1.2.9",
            versionLabel = LocalizedText(fa = "نسخه‌ی ۱٫۲٫۹", en = "Version 1.2.9", ar = "الإصدار 1.2.9"),
            released = true,
            headline = LocalizedText(
                fa = "خانه خلوت‌تر، اسکرول نرم‌تر، تلگرام واقعی‌تر",
                en = "Cleaner Home, smoother scrolling, real Telegram proof",
                ar = "رئيسية أنظف، تمرير أنعم، وإثبات حقيقي لتيليغرام",
            ),
            items = listOf(
                Item(
                    title = LocalizedText(
                        fa = "کارت «بهترین اتصال» حذف شد",
                        en = "Best Connection card removed",
                        ar = "حُذفت بطاقة «أفضل اتصال»",
                    ),
                    body = LocalizedText(
                        fa = "کارت بهترین اتصال از خانه کاملاً حذف شد و فقط دکمه‌ی تشخیص روی کارت اصلی ماند؛ منطق انتخاب بهترین مسیر و جابه‌جایی خودکار در پس‌زمینه می‌ماند، بدون کارت و ورودی تکراری.",
                        en = "The Best Connection card is gone from Home and only the diagnosis pill on the hero remains; best-route planning and auto-failover keep working internally, with no duplicate card or entry.",
                        ar = "حُذفت بطاقة أفضل اتصال من الرئيسية وبقي زر التشخيص على البطاقة الرئيسية فقط؛ تخطيط أفضل مسار والتبديل التلقائي يعملان داخلياً بلا بطاقة أو مدخل مكرر.",
                    ),
                ),
                Item(
                    title = LocalizedText(
                        fa = "اسکرول کانفیگ‌ها نرم شد",
                        en = "Config scrolling is smooth now",
                        ar = "تمرير الإعدادات صار ناعماً",
                    ),
                    body = LocalizedText(
                        fa = "جعبه‌ی داخلی کانفیگ‌های عمومی که حرکت انگشت و پرتاب اسکرول را گیر می‌انداخت حذف شد؛ حالا همه‌ی کانفیگ‌ها در یک لیست واحد با یک اسکرول نرم حرکت می‌کنند و کارت آخر بالای ناوبری و دکمه‌ی ساخت کامل دیده می‌شود.",
                        en = "The inner public-config box that trapped drags and flings is gone; every config now moves in one list with one smooth scroll, and the last card rests fully visible above the navigation and create button.",
                        ar = "حُذف الصندوق الداخلي الذي كان يحبس السحب والتمرير؛ الآن تتحرك كل الإعدادات في قائمة واحدة بتمرير ناعم، والبطاقة الأخيرة ظاهرة كاملة فوق التنقل وزر الإنشاء.",
                    ),
                ),
                Item(
                    title = LocalizedText(
                        fa = "«متصل» یعنی تلگرام هم کار می‌کند",
                        en = "Connected means Telegram works too",
                        ar = "«متصل» يعني أن تيليغرام يعمل أيضاً",
                    ),
                    body = LocalizedText(
                        fa = "حالا پیش از نمایش «متصل» برای کانفیگ‌ها، علاوه بر ترافیک واقعی وب، مسیر UDP/DNS و رسیدن به دیتاسنتر تلگرام هم آزموده می‌شود؛ IPv6 به‌جای هنگ‌کردن سریع رد می‌شود تا برنامه‌ها فوری روی IPv4 بیایند و اتصال‌های بلندعمر دیرتر قطع می‌شوند.",
                        en = "Before a config may read Connected, the UDP/DNS relay and Telegram datacenter reachability are now proven alongside real web traffic; IPv6 is refused instantly instead of hanging so apps fall back to IPv4 at once, and long-lived connections are reaped later.",
                        ar = "قبل أن يظهر «متصل» لأي إعداد، يُثبَت الآن مسار UDP/DNS والوصول إلى مركز بيانات تيليغرام إلى جانب حركة الويب الحقيقية؛ وIPv6 يُرفض فوراً بدل التعليق لتعود التطبيقات إلى IPv4 مباشرة، والاتصالات الطويلة تُقطع متأخراً.",
                    ),
                ),
                Item(
                    title = LocalizedText(
                        fa = "منوها و دیالوگ‌ها هم پریمیوم شدند",
                        en = "Menus and dialogs went premium too",
                        ar = "القوائم والحوارات صارت فاخرة أيضاً",
                    ),
                    body = LocalizedText(
                        fa = "منوهای قدیمی، دیالوگ‌ها، گزینه‌های تنظیمات و ادیتور، لاگ و تشخیص با همان زبان بصری کارت‌های اصلی بازطراحی شدند؛ انیمیشن‌ها سبک و یک‌باره‌اند و با کاهش حرکت یا باتری کم کاملاً می‌ایستند.",
                        en = "The old menus, dialogs, settings and editor options, logs and diagnosis now speak the same visual language as the main cards; animations are light and one-shot, and stop completely under reduce-motion or low battery.",
                        ar = "القوائم القديمة والحوارات وخيارات الإعدادات والمحرر والسجل والتشخيص تتكلم الآن اللغة البصرية نفسها كبطاقات الرئيسية؛ الحركات خفيفة ولمرة واحدة، وتتوقف تماماً مع تقليل الحركة أو ضعف البطارية.",
                    ),
                ),
            ),
        ),
        Entry(
            key = "1.2.8",
            versionLabel = LocalizedText(fa = "نسخه‌ی ۱٫۲٫۸", en = "Version 1.2.8", ar = "الإصدار 1.2.8"),
            released = true,
            headline = LocalizedText(
                fa = "تشخیص و بهترین اتصال، جدا و بدون تکرار",
                en = "Diagnosis and Best connection, separate and de-duplicated",
                ar = "التشخيص وأفضل اتصال، منفصلان وبلا تكرار",
            ),
            items = listOf(
                Item(
                    title = LocalizedText(
                        fa = "هرکدام یک کار",
                        en = "Each does one job",
                        ar = "لكلٍّ وظيفة واحدة",
                    ),
                    body = LocalizedText(
                        fa = "«تشخیص اتصال» فقط تست و تحلیل می‌کند و خودش وصل نمی‌کند؛ «بهترین اتصال» بدون تست تازه، با یک ضربه به بهترین مسیر اندازه‌گیری‌شده وصل می‌شود. ورودی تکراری تشخیص و کارت پیشنهاد قدیمی از خانه حذف شدند.",
                        en = "Connection diagnosis only tests and analyses and never connects you; Best connection runs no new test and connects in one tap to the best measured route. The duplicate diagnosis entry and the old suggestion card were removed from Home.",
                        ar = "«تشخيص الاتصال» يختبر ويحلل فقط ولا يصلك بنفسه؛ و«أفضل اتصال» لا يشغّل اختباراً جديداً ويصلك بلمسة واحدة بأفضل مسار مقاس. حُذف مدخل التشخيص المكرر وبطاقة الاقتراح القديمة من الرئيسية.",
                    ),
                ),
                Item(
                    title = LocalizedText(
                        fa = "سریع‌تر و سبک‌تر، بدون گزینه تازه",
                        en = "Faster and lighter, no new options",
                        ar = "أسرع وأخف، بلا خيارات جديدة",
                    ),
                    body = LocalizedText(
                        fa = "تست دسته‌ای کانفیگ‌های عمومی موازی‌تر شد و برای سرورهای سریع نمونه دوم حذف شد تا سریع‌ترین زودتر پیدا شود؛ برنامه‌ریزی بهترین اتصال هم هنگام تست سبک‌تر شد و تغییر گزینه برتر نرم انیمیشن دارد.",
                        en = "The public-config batch test runs wider in parallel and skips the second sample for already-fast servers, so the fastest is found sooner; best-connection planning is lighter during a sweep and the top pick now changes with a soft animation.",
                        ar = "اختبار الإعدادات العامة صار أوسع توازياً ويتخطى العينة الثانية للخوادم السريعة أصلاً، فيُعثر على الأسرع أبكر؛ وتخطيط أفضل اتصال أخف أثناء الاختبار وتغيّر الخيار الأول بحركة ناعمة.",
                    ),
                ),
            ),
        ),
        Entry(
            key = "1.2.7",
            versionLabel = LocalizedText(fa = "نسخه‌ی ۱٫۲٫۷", en = "Version 1.2.7", ar = "الإصدار 1.2.7"),
            released = true,
            headline = LocalizedText(
                fa = "بهترین اتصال، سپر نشتی و نمره‌های صادقانه",
                en = "Best connection, leak shield and honest scores",
                ar = "أفضل اتصال ودرع تسرب ونتائج صادقة",
            ),
            items = listOf(
                Item(
                    title = LocalizedText(
                        fa = "بهترین اتصال با یک ضربه",
                        en = "One-tap best connection",
                        ar = "أفضل اتصال بلمسة واحدة",
                    ),
                    body = LocalizedText(
                        fa = "کارت تازه‌ی خانه بهترین گزینه‌ی اندازه‌گیری‌شده روی همین شبکه را نشان می‌دهد و با یک ضربه وصل می‌شود؛ اگر خطا بدهد، گزینه‌ی اندازه‌گیری‌شده‌ی بعدی خودکار ادامه می‌دهد. بدون اندازه‌گیری، هیچ حدسی «بهترین» نمی‌شود.",
                        en = "The new Home card shows the best measured option on this network and connects in one tap; if it fails, the next measured candidate takes over automatically. With no measurement, no guess is ever called best.",
                        ar = "تعرض بطاقة الرئيسية الجديدة أفضل خيار مقاس على هذه الشبكة وتتصل بلمسة واحدة؛ إذا فشل، يتولى المرشح المقاس التالي تلقائياً. وبدون قياس، لا يُسمّى أي تخمين الأفضل.",
                    ),
                ),
                Item(
                    title = LocalizedText(
                        fa = "سپر نشتی",
                        en = "Leak shield",
                        ar = "درع التسرب",
                    ),
                    body = LocalizedText(
                        fa = "صفحه‌ی تازه‌ی سپر نشتی برای IP و DNS و IPv6 و قطع اضطراری و تونل جداگانه می‌گوید چه چیزی واقعاً ثابت شده و چه چیزی ثابت نشده؛ «ثابت‌نشده» دیگر شبیه «محافظت‌شده» دیده نمی‌شود.",
                        en = "The new leak-shield page says, for IP, DNS, IPv6, kill switch and split tunneling, what is actually proven and what is not; not proven no longer looks like protected.",
                        ar = "تقول صفحة درع التسرب الجديدة، لعناوين IP وDNS وIPv6 وحظر الحركة والنفق المنفصل، ما هو مثبت فعلاً وما هو غير مثبت؛ وغير المثبت لم يعد يبدو محمياً.",
                    ),
                ),
                Item(
                    title = LocalizedText(
                        fa = "گزارش خطای پاک‌سازی‌شده",
                        en = "Sanitized bug report",
                        ar = "تقرير خطأ منقّح",
                    ),
                    body = LocalizedText(
                        fa = "گزارش خطا پیش از ارسال دقیقاً همان چیزی را نشان می‌دهد که فرستاده می‌شود و به‌صورت پیش‌فرض IP و دامنه و رمز و توکن و لینک کانفیگ را حذف می‌کند. کپی لاگ و گزارش خرابی هم پیش‌فرض پاک‌سازی می‌شوند.",
                        en = "The bug report shows exactly what will be sent before you send it, and by default removes IPs, hosts, passwords, tokens and config links. Log and crash copies are sanitized by default too.",
                        ar = "يعرض تقرير الخطأ بالضبط ما سيُرسَل قبل إرساله، ويحذف افتراضياً عناوين IP والنطاقات وكلمات المرور والرموز وروابط الإعدادات. ونسخ السجل وتقرير الأعطال منقّحة افتراضياً أيضاً.",
                    ),
                ),
                Item(
                    title = LocalizedText(
                        fa = "نمره‌ی سلامت هر کانفیگ",
                        en = "A health score for every config",
                        ar = "نتيجة صحة لكل إعداد",
                    ),
                    body = LocalizedText(
                        fa = "تأخیر، پایداری سابقه و اثبات واقعی تانل در یک نمره جمع می‌شود؛ روی آن نوشته می‌شود که فقط تست TCP است یا تانل واقعاً اثبات شده. وقتی داده کافی نباشد، به‌جای نمره‌ی ساختگی می‌گوید هنوز شواهد کافی نیست.",
                        en = "Latency, history stability and real tunnel proof combine into one score, labelled as TCP-only or truly tunnel-proven. When there is not enough evidence it says so instead of inventing a number.",
                        ar = "يجمع زمن الاستجابة واستقرار السجل وإثبات النفق الحقيقي في نتيجة واحدة، موسومة بأنها TCP فقط أو مثبتة النفق حقاً. وعندما لا تكفي الأدلة يقول ذلك بدلاً من اختراع رقم.",
                    ),
                ),
                Item(
                    title = LocalizedText(
                        fa = "مسیرهای اثبات‌شده",
                        en = "Proven routes only",
                        ar = "المسارات المثبتة فقط",
                    ),
                    body = LocalizedText(
                        fa = "فقط مسیری «اثبات‌شده» نشان داده می‌شود که با درخواست واقعی از داخل تانل اندازه‌گیری شده باشد؛ حدس و تست ساده‌ی اتصال دیگر برچسب اثبات نمی‌گیرد.",
                        en = "A route is only highlighted as proven when a real request through the tunnel measured it; a guess or a plain connect test no longer earns that label.",
                        ar = "لا يُبرَز المسار كمثبت إلا عندما يقيسه طلب حقيقي عبر النفق؛ فالتخمين أو اختبار اتصال بسيط لم يعد يستحق هذا الوصف.",
                    ),
                ),
                Item(
                    title = LocalizedText(
                        fa = "صفحه‌ی «تازه‌ها»",
                        en = "This What's New page",
                        ar = "صفحة «الجديد» هذه",
                    ),
                    body = LocalizedText(
                        fa = "از این به بعد تغییرات هر نسخه همین‌جا، کوتاه و صادقانه نوشته می‌شود تا بدانی دقیقاً چه چیزی عوض شده.",
                        en = "From now on each version's changes are written here, briefly and honestly, so you know exactly what changed.",
                        ar = "من الآن تُكتب تغييرات كل إصدار هنا، باختصار وصدق، لتعرف بالضبط ما الذي تغيّر.",
                    ),
                ),
            ),
        ),
        Entry(
            key = "1.2.6",
            versionLabel = LocalizedText(fa = "نسخه‌ی ۱٫۲٫۶", en = "Version 1.2.6", ar = "الإصدار 1.2.6"),
            released = true,
            headline = LocalizedText(
                fa = "اتصال صادقانه‌تر، باتری کمتر، دکمه و ناوبری درست‌تر",
                en = "More honest connection, less battery, better button and navigation",
                ar = "اتصال أصدق وبطارية أقل وزر وتنقّل أفضل",
            ),
            items = listOf(
                Item(
                    title = LocalizedText(
                        fa = "«متصل» یعنی واقعاً متصل",
                        en = "Connected means really connected",
                        ar = "متصل يعني متصلاً حقاً",
                    ),
                    body = LocalizedText(
                        fa = "برنامه فقط وقتی «متصل» نشان می‌دهد که پاسخ واقعی از داخل تانل برگشته باشد؛ کانفیگی که فقط ظاهراً وصل می‌شود دیگر سبز نمی‌شود.",
                        en = "The app only shows connected after a real response comes back through the tunnel; a config that merely looks connected no longer turns green.",
                        ar = "لا يعرض التطبيق «متصل» إلا بعد عودة رد حقيقي عبر النفق؛ والإعداد الذي يبدو متصلاً فقط لم يعد يتحول إلى الأخضر.",
                    ),
                ),
                Item(
                    title = LocalizedText(
                        fa = "مصرف باتری کمتر",
                        en = "Lower battery use",
                        ar = "استهلاك بطارية أقل",
                    ),
                    body = LocalizedText(
                        fa = "انیمیشن‌های پس‌زمینه محدود شد و بررسی‌های دوره‌ای سبک‌تر شدند تا برنامه در پس‌زمینه بی‌دلیل بیدار نماند.",
                        en = "Ambient animation is capped and periodic checks are lighter, so the app does not keep waking up in the background for nothing.",
                        ar = "الحركة المحيطة محدودة والفحوص الدورية أخف، فلا يبقى التطبيق يستيقظ في الخلفية بلا سبب.",
                    ),
                ),
                Item(
                    title = LocalizedText(
                        fa = "دکمه‌ی ساخت کانفیگ و ناوبری",
                        en = "Create button and navigation",
                        ar = "زر الإنشاء والتنقّل",
                    ),
                    body = LocalizedText(
                        fa = "دکمه‌ی ساخت کانفیگ پایین‌تر و کنار ناوبری نشست و هندسه‌ی نوار ناوبری اصلاح شد تا چیزی روی هم نیفتد و همه‌چیز کامل دیده شود.",
                        en = "The create-config button sits lower, next to the navigation, and the navigation bar geometry was fixed so nothing overlaps and everything stays fully visible.",
                        ar = "يجلس زر إنشاء الإعداد أخفض، بجوار التنقّل، وأُصلحت هندسة شريط التنقّل فلا شيء يتداخل وكل شيء يبقى ظاهراً بالكامل.",
                    ),
                ),
                Item(
                    title = LocalizedText(
                        fa = "گزینه‌ی قطع اضطراری (Kill switch)",
                        en = "Kill-switch option",
                        ar = "خيار حظر الحركة عند الانقطاع",
                    ),
                    body = LocalizedText(
                        fa = "در تنظیمات، راه میان‌بُر تنظیمات VPN اندروید اضافه شد تا با «همیشه روشن» و «قطع ترافیک بدون VPN» اگر تانل افتاد چیزی نشت نکند.",
                        en = "Settings gained a shortcut to Android's VPN options, so Always-on VPN and Block connections without VPN can stop any leak if the tunnel drops.",
                        ar = "حصلت الإعدادات على اختصار إلى خيارات VPN في أندرويد، ليوقف VPN دائم التشغيل وحظر الاتصالات بدون VPN أي تسرب إذا سقط النفق.",
                    ),
                ),
                Item(
                    title = LocalizedText(
                        fa = "تست کانفیگ‌ها دقیق‌تر شد",
                        en = "Sharper config testing",
                        ar = "اختبار إعدادات أدق",
                    ),
                    body = LocalizedText(
                        fa = "نتیجه‌های قدیمی دیگر «سریع‌ترین» را انتخاب نمی‌کنند و کانفیگ مرده یا کند برنده نمی‌شود؛ انتخاب سریع‌ترین فقط از اندازه‌گیری تازه می‌آید.",
                        en = "Stale results no longer pick the fastest config, and a dead or slow config cannot win; the fastest pick comes only from fresh measurements.",
                        ar = "النتائج القديمة لم تعد تختار أسرع إعداد، والإعداد الميت أو البطيء لا يمكنه الفوز؛ فاختيار الأسرع يأتي فقط من قياسات جديدة.",
                    ),
                ),
            ),
        ),
    )

    /** The entry the show-once flow presents, if any. */
    fun current(): Entry? = entries.firstOrNull { it.key == CURRENT_KEY }

    /**
     * Show-once decision, pure for testing: show when the current entry
     * has not been seen yet. A fresh install (nothing seen, no previous
     * version) does NOT get a what's-new wall on first launch - the
     * notes stay reachable from Settings > About instead.
     */
    fun shouldShow(seenKey: String?, isFreshInstall: Boolean): Boolean {
        if (isFreshInstall) return false
        return seenKey != CURRENT_KEY
    }
}
