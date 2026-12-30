package com.tuvin.pixelautomations.voice

import com.tuvin.pixelautomations.model.AppRef
import com.tuvin.pixelautomations.model.Apps
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.BtDevice
import com.tuvin.pixelautomations.model.Place
import com.tuvin.pixelautomations.setup.bare
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap

/** Apps by what they are for. What they are called differs from phone to phone. */
enum class Role { CAMERA, PHONE, CONTACTS, MESSAGES, MAIL, BROWSER, CALENDAR, CLOCK, CALCULATOR, SETTINGS, GALLERY, MAPS, MUSIC, FILES, STORE, WEATHER }

/** What this phone has. Someone who names an app, a place or a device means one of these. */
class Known(
    val apps: List<AppRef> = emptyList(),
    val roles: Map<Role, AppRef> = emptyMap(),
    val places: List<Place> = emptyList(),
    val devices: List<BtDevice> = emptyList(),
    /** Those of [devices] that are a car. */
    val cars: List<BtDevice> = emptyList(),
    val networks: List<String> = emptyList(),
    val shortcuts: List<Automation> = emptyList(),
    /** ISO numbers of the days people work here: Sunday to Thursday in Israel. */
    val workdays: Set<Int> = setOf(1, 2, 3, 4, 5),
    /** The phone's own app for texts. */
    val textApp: String = Apps.MESSAGES,
    val homeAssistant: Boolean = false,
    /** Whether Cuelet can switch Wi-Fi and the like back by itself. */
    val shizuku: Boolean = false,
    /** For “tomorrow” and “in two hours”. */
    val now: () -> LocalDateTime = LocalDateTime::now,
) {
    /** The app that was named, also when it was written as it sounds: “ספוטיפיי” is Spotify. */
    fun app(said: String): AppRef? {
        val name = said.squeezed()
        if (name.isEmpty()) return null
        return appCalled(said) ?: roleNames[name]?.let(roles::get) ?: best(apps, said) { it.name }
    }

    /** Only the app that is called just like this. One that sounds like it could be a person, in “Dan sends me a message”. */
    fun appCalled(said: String): AppRef? =
        exact(apps, said) { it.name } ?: aliases[said.squeezed()]?.let { packages -> apps.firstOrNull { it.pkg in packages } }

    /** Only by its whole name, because what stands behind a place may be the next step. */
    fun place(said: String): Place? = exact(places, said) { it.name } ?: sameAs(said)?.let { same -> places.firstOrNull { form(it.name).squeezed in same } }
    fun device(said: String): BtDevice? = named(devices, said) { it.name } ?: said.replace(kindOfDevice, " ").takeIf { it.squeezed().length >= 2 }?.let { name -> named(devices, name) { it.name } }
    fun network(said: String): String? = named(networks, said) { it }
    fun shortcut(said: String): Automation? = named(shortcuts, said) { it.title }

    /** A name as it is compared. There can be hundreds of apps, and one sentence is compared with all of them again and again. */
    private class Form(name: String) {
        val words = name.words()
        val squeezed = name.squeezed()
        val sounds by lazy { name.sounds() }
    }
    private val forms = ConcurrentHashMap<String, Form>()
    private fun form(name: String) = forms.getOrPut(name) { Form(name) }

    /** The one that is called just like this. */
    fun <T> exact(all: List<T>, said: String, name: (T) -> String): T? = said.squeezed().let { wanted -> all.firstOrNull { form(name(it)).squeezed == wanted } }

    private fun <T> named(all: List<T>, said: String, name: (T) -> String): T? = exact(all, said, name) ?: best(all, said, name)

    /** The one whose name begins like what was said, has all its words, or sounds the same. The shortest of several. */
    private fun <T> best(all: List<T>, said: String, name: (T) -> String): T? {
        val wanted = said.squeezed()
        val words = said.words()
        val sounds = said.sounds()
        return all.mapNotNull { one ->
            val form = form(name(one))
            val squeezed = form.squeezed
            val own = form.words
            val score = when {
                wanted.length >= 4 && squeezed.startsWith(wanted) -> 5
                words.isNotEmpty() && own.containsAll(words) -> 4
                // “Google Maps” where the phone just says “Maps”
                squeezed.length >= 3 && own.isNotEmpty() && words.containsAll(own) && (words - own.toSet()).all { it in makers } -> 3
                sounds.any { a -> a.length >= 3 && form.sounds.any { it == a || a.length >= 5 && it.startsWith(a) } } -> 2
                sounds.any { a -> a.length >= 5 && form.sounds.any { it.length >= 5 && it.offBy(a) <= 1 } } -> 1
                else -> return@mapNotNull null
            }
            one to score
        }.sortedWith(compareByDescending<Pair<T, Int>> { it.second }.thenBy { name(it.first).length }).firstOrNull()?.first
    }
}

private val makers = "google samsung microsoft xiaomi mi huawei oppo sony the my app גוגל סמסונג אפליקציית אפליקציה ה".split(' ').toSet()
private val kindOfDevice = Regex("(?<!\\p{L})(?:bluetooth|speakers?|soundbar|headphones|headset|earbuds|buds|stereo|car|watch|ה?רמקול|ה?רמקולים|ה?אוזניות|ה?אוזניה|ה?רכב|ה?אוטו|ה?שעון|בלוטות'?|ה)(?!\\p{L})", RegexOption.IGNORE_CASE)

private val noLetters = Regex("[^\\p{L}\\p{N}+]+")
private fun String.words(): List<String> = bare().lowercase().split(noLetters).filter { it.isNotEmpty() }
internal fun String.squeezed(): String = words().joinToString("").replace("+", "plus")

/**
 * How a name sounds, with only its consonants and one letter for each group that sounds alike, so that a name in Hebrew letters
 * finds the same one in Latin letters. A “ch” can be that of Chrome or that of Chat, so there may be two.
 */
internal fun String.sounds(): Set<String> {
    val name = squeezed()
    return if (name.any { it in 'א'..'ת' }) setOf(hebrewSound(this)) else setOf(latinSound(name.replace("ch", "k")), latinSound(name.replace("ch", "C")))
}

private fun latinSound(name: String): String {
    val s = name.replace("sh", "C").replace("ph", "f").replace("ck", "k").replace("qu", "kv").replace("x", "ks").replace("wh", "v")
    return buildString {
        s.forEachIndexed { i, c ->
            val next = s.getOrNull(i + 1)
            append(
                when (c) {
                    'a', 'e', 'i', 'o', 'u' -> if (i == 0) 'a' else return@forEachIndexed
                    'h' -> if (i == 0) 'h' else return@forEachIndexed
                    'y' -> if (i == 0) 'y' else return@forEachIndexed
                    'b', 'v', 'w' -> 'b'
                    'f', 'p' -> 'p'
                    'c' -> if (next == 'e' || next == 'i' || next == 'y') 's' else 'k'
                    'k', 'q' -> 'k'
                    'g', 'j' -> 'g'
                    else -> c
                },
            )
        }
    }.single()
}

private fun hebrewSound(name: String): String {
    val s = name.lowercase().replace(Regex("[צץ]['׳]"), "C").replace(Regex("[^\\p{L}\\p{N}+]"), "").replace("+", "plus").replace("וו", "B")
    return buildString {
        s.forEachIndexed { i, c ->
            append(
                when (c) {
                    'א', 'ע' -> if (i == 0) 'a' else return@forEachIndexed
                    'ה' -> if (i == 0) 'h' else return@forEachIndexed
                    'י' -> if (i == 0) 'y' else return@forEachIndexed
                    'ו' -> if (i == 0) 'b' else return@forEachIndexed
                    'ב', 'B' -> 'b'
                    'פ', 'ף' -> 'p'
                    'כ', 'ך', 'ק', 'ח' -> 'k'
                    'ג' -> 'g'
                    'ד' -> 'd'
                    'ט', 'ת' -> 't'
                    'ס', 'צ', 'ץ' -> 's'
                    'ז' -> 'z'
                    'ש' -> 'C'
                    'מ', 'ם' -> 'm'
                    'נ', 'ן' -> 'n'
                    'ל' -> 'l'
                    'ר' -> 'r'
                    else -> c
                },
            )
        }
    }.single()
}

/** Without the second of two equal letters next to each other. */
private fun String.single(): String = filterIndexed { i, c -> i == 0 || this[i - 1] != c }

/** How many letters have to be changed, added or left out to get [other]. */
private fun String.offBy(other: String): Int {
    var row = IntArray(other.length + 1) { it }
    forEachIndexed { i, c ->
        val next = IntArray(other.length + 1)
        next[0] = i + 1
        for (j in other.indices) next[j + 1] = minOf(next[j] + 1, row[j + 1] + 1, row[j] + if (c == other[j]) 0 else 1)
        row = next
    }
    return row[other.length]
}

/** Places people call by more than one name. */
private val placeNames = listOf(
    setOf("home", "house", "myhome", "myhouse", "myplace", "הבית", "בית", "הביתה"),
    setOf("work", "office", "theoffice", "myoffice", "mywork", "העבודה", "עבודה", "המשרד", "משרד", "לעבודה"),
    setOf("gym", "thegym", "חדרכושר", "חדרהכושר", "המכון", "מכוןהכושר"),
    setOf("school", "ביתספר", "ביתהספר"),
)
private fun sameAs(said: String): Set<String>? = placeNames.firstOrNull { said.squeezed() in it }

/** Whether it is a place for certain, although this phone doesn't know where. */
internal fun isPlace(said: String): Boolean = sameAs(said) != null || said.squeezed() in otherPlaces
private val otherPlaces = ("kindergarten nursery daycare university college campus supermarket store shop mall airport station trainstation busstop church synagogue mosque library hospital clinic " +
    "doctor doctors dentist pool beach park parents myparents parentshouse restaurant cafe hotel garage pharmacy " +
    "גן הגן גןהילדים אוניברסיטה האוניברסיטה מכללה המכללה סופר הסופר סופרמרקט קניון הקניון שדההתעופה שדהתעופה תחנה התחנה תחנתהרכבת תחנתרכבת ביתכנסת ביתהכנסת ספרייה הספרייה ביתחולים ביתהחולים " +
    "קופתחולים קופתהחולים בריכה הבריכה ים הים חוף החוף פארק הפארק הורים ההורים סבתא סבא חניון החניון ביתמרקחת ביתהמרקחת ביתקפה ביתהקפה מסעדה המסעדה מילואים בסיס הבסיס").split(' ').toSet()

/** How well-known apps are called when neither their name nor its sound says it. */
private val aliases: Map<String, Set<String>> = buildMap {
    fun add(names: String, vararg packages: String) = names.split(' ').forEach { put(it, packages.toSet()) }
    add("whatsapp whatsup whatsap וואטסאפ ווטסאפ וואצאפ ווצאפ וואטסאפ ואטסאפ", "com.whatsapp", "com.whatsapp.w4b")
    add("waze ways וייז ווייז ויז וויז", "com.waze")
    add("youtube utube יוטיוב", "com.google.android.youtube")
    add("youtubemusic יוטיובמיוזיק", "com.google.android.apps.youtube.music")
    add("googlemaps maps גוגלמפות מפות גוגלמאפס", "com.google.android.apps.maps")
    add("gmail ג'ימייל גימייל גמייל גיימייל", "com.google.android.gm")
    add("chrome googlechrome כרום גוגלכרום", "com.android.chrome")
    add("facebook פייסבוק", "com.facebook.katana", "com.facebook.lite")
    add("messenger מסנגר", "com.facebook.orca")
    add("instagram insta אינסטגרם אינסטה", "com.instagram.android")
    add("telegram טלגרם", "org.telegram.messenger")
    add("tiktok טיקטוק", "com.zhiliaoapp.musically", "com.ss.android.ugc.trill")
    add("x twitter טוויטר אקס", "com.twitter.android")
    add("zoom זום", "us.zoom.videomeetings")
    add("uber אובר", "com.ubercab")
    add("chatgpt צאטגיפיטי ציאטגיפיטי צאטגיפטי", "com.openai.chatgpt")
    add("claude קלוד", "com.anthropic.claude")
    add("gemini גמיני גמני", "com.google.android.apps.bard")
    add("googlephotos photos תמונות גוגלתמונות", "com.google.android.apps.photos")
    add("playstore googleplay חנותהפליי גוגלפליי הפלייסטור פלייסטור", "com.android.vending")
    add("wolt וולט", "com.wolt.android")
    add("slack סלאק", "com.Slack")
    add("bit ביט", "com.bnhp.payments.paymentsapp")
}

private val roleNames: Map<String, Role> = buildMap {
    fun add(role: Role, names: String) = names.split(' ').forEach { put(it, role) }
    add(Role.CAMERA, "camera מצלמה")
    add(Role.PHONE, "phone dialer dialler telephone טלפון חייגן")
    add(Role.CONTACTS, "contacts addressbook אנשיקשר")
    add(Role.MESSAGES, "messages texts sms messaging הודעות מסרונים")
    add(Role.MAIL, "mail email emails inbox דואר מייל אימייל מיילים")
    add(Role.BROWSER, "browser internet web דפדפן אינטרנט")
    add(Role.CALENDAR, "calendar יומן לוחשנה")
    add(Role.CLOCK, "clock שעון")
    add(Role.CALCULATOR, "calculator מחשבון")
    add(Role.SETTINGS, "settings הגדרות")
    add(Role.GALLERY, "gallery photos pictures images גלריה תמונות")
    add(Role.MAPS, "maps map navigation מפות מפה ניווט")
    add(Role.MUSIC, "music musicapp musicplayer מוזיקה מוסיקה נגן")
    add(Role.FILES, "files filemanager myfiles קבצים")
    add(Role.STORE, "store appstore marketplace חנות חנותהאפליקציות")
    add(Role.WEATHER, "weather forecast מזגאוויר מזגהאוויר תחזית")
}
