package com.android.ritim.data

import com.android.ritim.R
import com.android.ritim.data.model.RadioStation
import java.util.Locale

/**
 * Sorts radio stations into categories (by their tags and name) and provinces.
 *
 * Radio Browser's tags are free text in any language ("türkü", "turkish folk", "thm"...), so
 * each category matches a list of words. A station can be in several categories.
 */
object RadioCatalog {
    // First: everything below uses it while the object is initialized
    private val TURKISH = Locale.forLanguageTag("tr")

    enum class Category(
        val title: Int,
        val colors: Pair<Long, Long>,
        keywords: List<String>,
    ) {
        POP(
            R.string.radio_category_pop, 0xFFD81B60 to 0xFFFF6F91,
            listOf("pop", "turkce pop", "turkish pop", "hit", "hits", "top 40", "top40", "top"),
        ),
        FOLK(
            R.string.radio_category_folk, 0xFF6D4C41 to 0xFFC08A5B,
            listOf(
                "turku", "turkuler", "halk", "turk halk", "thm", "folk", "turkish folk",
                "anadolu", "bozlak", "saz", "baglama",
            ),
        ),
        ARABESK(
            R.string.radio_category_arabesk, 0xFF4527A0 to 0xFF9575CD,
            listOf("arabesk", "arabesque", "fantezi", "fantazi"),
        ),
        CLASSICAL_TURKISH(
            R.string.radio_category_classical_turkish, 0xFF00695C to 0xFF4DB6AC,
            listOf(
                "turk sanat", "sanat", "tsm", "fasil", "turkish classical", "klasik turk",
                "turk sanat muzigi",
            ),
        ),
        RAP(
            R.string.radio_category_rap, 0xFF212121 to 0xFF757575,
            listOf("rap", "hip hop", "hiphop", "hip-hop", "r&b", "rnb", "trap", "urban"),
        ),
        ROCK(
            R.string.radio_category_rock, 0xFFB71C1C to 0xFFE57373,
            listOf("rock", "metal", "alternative", "alternatif", "indie", "punk", "grunge"),
        ),
        DANCE(
            R.string.radio_category_dance, 0xFF1565C0 to 0xFF64B5F6,
            listOf(
                "dance", "electronic", "elektronik", "house", "edm", "techno", "trance",
                "club", "deep house", "disco",
            ),
        ),
        NOSTALGIA(
            R.string.radio_category_nostalgia, 0xFFEF6C00 to 0xFFFFB74D,
            listOf(
                "nostalji", "nostalgia", "oldies", "retro", "60s", "70s", "80s", "90s",
                "60lar", "70ler", "80ler", "90lar", "eski", "yesilcam", "plak",
            ),
        ),
        JAZZ(
            R.string.radio_category_jazz, 0xFF37474F to 0xFF90A4AE,
            listOf("jazz", "caz", "blues", "soul", "lounge", "chill", "chillout", "smooth"),
        ),
        CLASSICAL(
            R.string.radio_category_classical, 0xFF5D4037 to 0xFFA1887F,
            listOf("classical", "klasik", "opera", "senfoni", "symphony", "barok"),
        ),
        REGIONAL(
            R.string.radio_category_regional, 0xFF2E7D32 to 0xFF81C784,
            listOf(
                "yoresel", "karadeniz", "kurtce", "kurdish", "kurdi", "roman", "laz", "zaza",
                "oyun havasi", "ege", "trakya", "azeri", "azerbaycan",
            ),
        ),
        RELIGIOUS(
            R.string.radio_category_religious, 0xFF00838F to 0xFF4DD0E1,
            listOf(
                "dini", "islam", "islamic", "islami", "ilahi", "ilahiler", "kuran", "quran",
                "tasavvuf", "sufi", "religious", "religion", "christian", "gospel", "dua",
            ),
        ),
        NEWS(
            R.string.radio_category_news, 0xFF455A64 to 0xFF78909C,
            listOf(
                "haber", "news", "talk", "sohbet", "gundem", "ekonomi", "politika",
                "public radio",
            ),
        ),
        SPORTS(
            R.string.radio_category_sports, 0xFF1B5E20 to 0xFF66BB6A,
            listOf("spor", "sport", "sports", "futbol", "football", "soccer"),
        ),
        KIDS(
            R.string.radio_category_kids, 0xFFF9A825 to 0xFFFFE082,
            listOf("cocuk", "kids", "children", "masal"),
        );

        internal val normalizedKeywords = keywords.map { " ${normalize(it)} " }
    }

    /**
     * Categories of [station].
     */
    fun categoriesOf(station: RadioStation): Set<Category> {
        val text = " ${normalize("${station.tags.orEmpty()} ${station.name}")} "
        return Category.entries.filterTo(mutableSetOf()) { category ->
            category.normalizedKeywords.any { text.contains(it) }
        }
    }

    /**
     * Province of [station]: Radio Browser's state when set, else a province named in the
     * station's name ("Radyo Bursa"). Only Turkish provinces are recognized in names, other
     * countries use the state as it is.
     */
    fun provinceOf(station: RadioStation): String? {
        val state = station.state?.trim()?.takeIf { it.isNotEmpty() }
        val isTurkey = station.country.equals("TR", ignoreCase = true)

        if (!isTurkey) {
            return state?.let { titleCase(it) }
        }

        state?.let { value ->
            val words = normalize(value)
                .replace(Regex("\\b(province|ili|il|merkez|turkey|turkiye)\\b"), " ")
                .split(' ')
                .filter { it.isNotEmpty() }
            matchProvince(words, allowAmbiguous = true)?.let { return it }
        }

        return matchProvince(normalize(station.name).split(' '), allowAmbiguous = false)
    }

    /**
     * The well known national stations among [stations], in the order of [WELL_KNOWN]: one
     * station each, the most listened ([stations] come most listened first) and preferably the
     * main stream ("Kral FM" rather than "Kral 45'lik" for Kral). Only for Turkey: elsewhere it's
     * empty and the most listened stations are shown instead.
     */
    fun wellKnown(stations: List<RadioStation>): List<RadioStation> {
        val exact = mutableMapOf<Int, RadioStation>()
        val prefix = mutableMapOf<Int, RadioStation>()

        for (station in stations) {
            if (!station.country.equals("TR", ignoreCase = true)) {
                continue
            }
            val names = nameForms(station.name)
            WELL_KNOWN.indexOfFirst { known -> known.variants.any { it in names.exact } }
                .takeIf { it >= 0 }
                ?.let { exact.putIfAbsent(it, station) }
            WELL_KNOWN.indexOfFirst { known ->
                known.variants.any { variant -> names.prefixes.any { it.startsWith(variant) } }
            }.takeIf { it >= 0 }?.let { prefix.putIfAbsent(it, station) }
        }

        return WELL_KNOWN.indices.mapNotNull { exact[it] ?: prefix[it] }
    }

    /**
     * The name to show for a station: the official name of well known ones ("JOY TÜRK
     * TURKEY" is "Joy Türk"), all caps names in normal case ("RADYO MAVI" is "Radyo Mavi").
     */
    fun displayName(name: String, countryCode: String?): String {
        val trimmed = name.trim().replace(SPACES, " ")
        if (countryCode.equals("TR", ignoreCase = true)) {
            val names = nameForms(trimmed)
            WELL_KNOWN.firstOrNull { known -> known.variants.any { it in names.exact } }
                ?.let { return it.name }
        }

        val letters = trimmed.filter { it.isLetter() }
        if (letters.length >= 3 && letters.all { it.isUpperCase() }) {
            return trimmed.split(' ').joinToString(" ") { word ->
                when (word in ACRONYMS) {
                    true -> word
                    false -> word.lowercase(TURKISH).replaceFirstChar { it.titlecase(TURKISH) }
                }
            }
        }

        return trimmed
    }

    private class NameForms(
        /** Normalized forms that must match a variant exactly */
        val exact: Set<String>,
        /** Normalized forms a variant may start */
        val prefixes: List<String>,
    )

    /**
     * Ways to compare a station name with [WELL_KNOWN] variants, each with spaces around:
     * as it is, without "FM"/"Radyo", and also without the country ("Virgin Radio Türkiye").
     */
    private fun nameForms(name: String): NameForms {
        val full = " ${normalize(name)} "
        val short = full.replace(GENERIC_WORDS, " ").replace(SPACES, " ")
        val bare = short.replace(EXTRA_WORDS, " ").replace(SPACES, " ")
        return NameForms(exact = setOf(full, short, bare), prefixes = listOf(full, short))
    }

    private class KnownStation(
        /** Official name, shown in the app */
        val name: String,
        variants: List<String>,
    ) {
        /** How stations are named in Radio Browser, normalized with spaces around */
        val variants = variants.map { " ${RadioCatalog.normalize(it)} " }
    }

    private val GENERIC_WORDS = Regex("\\b(fm|radyo|radio)\\b")
    private val EXTRA_WORDS = Regex(
        "\\b(turkey|turkiye|tr|turkiye nin|official|resmi|canli|live|yayin|online|hd|stream|" +
                "[0-9]+ ?kbps|[0-9]+k)\\b"
    )
    private val SPACES = Regex(" +")

    /** Words kept in capitals when a name is changed from all caps */
    private val ACRONYMS = setOf("FM", "AM", "TRT", "NTV", "CNN", "TV", "HD", "BBC", "DJ", "R&B")

    /**
     * National stations everyone knows, in the order they're shown. Variants are how the
     * station is named in Radio Browser, without "FM" and "Radyo"/"Radio".
     */
    private val WELL_KNOWN = listOf(
        KnownStation("Kral Pop", listOf("kral pop")),
        KnownStation("Kral FM", listOf("kral", "kral turk")),
        KnownStation("Power Türk", listOf("power turk")),
        KnownStation("Power Pop", listOf("power pop")),
        KnownStation("Power FM", listOf("power")),
        KnownStation("Süper FM", listOf("super")),
        KnownStation("Joy Türk", listOf("joy turk", "joyturk")),
        KnownStation("Metro FM", listOf("metro")),
        KnownStation("Radyo Fenomen", listOf("fenomen", "fenomen turk")),
        KnownStation(
            "Number One Türk",
            listOf("number one turk", "number1 turk", "numberone turk", "no1 turk"),
        ),
        KnownStation("Number One FM", listOf("number one", "number1", "numberone", "no1")),
        KnownStation("Virgin Radio", listOf("virgin")),
        KnownStation("Joy FM", listOf("joy")),
        KnownStation("Best FM", listOf("best")),
        KnownStation("Alem FM", listOf("alem")),
        KnownStation("Slow Türk", listOf("slow turk", "slowturk")),
        KnownStation("Radyo Seymen", listOf("seymen")),
        KnownStation("TRT FM", listOf("trt fm")),
        KnownStation("TRT Radyo 1", listOf("trt radyo 1", "trt radio 1", "trt 1")),
        KnownStation("TRT Nağme", listOf("trt nagme")),
        KnownStation("TRT Türkü", listOf("trt turku")),
        KnownStation("TRT Radyo 3", listOf("trt radyo 3", "trt radio 3", "trt 3")),
        KnownStation("TRT Radyo Haber", listOf("trt radyo haber", "trt haber", "radyo haber")),
        KnownStation("Radyo D", listOf("d", "radyo d")),
        KnownStation("Radyo 7", listOf("7", "radyo 7")),
        KnownStation("Radyo Viva", listOf("viva")),
        KnownStation("Pal Nostalji", listOf("pal nostalji")),
        KnownStation("Pal FM", listOf("pal")),
        KnownStation("Show Radyo", listOf("show")),
        KnownStation("Damar FM", listOf("damar")),
        KnownStation("Radyo 45lik", listOf("45lik", "45 lik")),
        KnownStation("NTV Radyo", listOf("ntv")),
        KnownStation("CNN Türk Radyo", listOf("cnn turk")),
        KnownStation("Radyo Sputnik", listOf("sputnik")),
        KnownStation("Radyospor", listOf("spor", "radyospor")),
        KnownStation("Radyo Eksen", listOf("eksen")),
        KnownStation("Açık Radyo", listOf("acik")),
        KnownStation("Kafa Radyo", listOf("kafa")),
        KnownStation("Radyo Trafik", listOf("trafik")),
        KnownStation("Radyo Mydonose", listOf("mydonose")),
        KnownStation("Radyo Voyage", listOf("voyage")),
    )

    private fun matchProvince(words: List<String>, allowAmbiguous: Boolean): String? {
        for (word in words) {
            if (!allowAmbiguous && word in AMBIGUOUS_NAMES) {
                continue
            }
            PROVINCES_BY_KEY[word]?.let { return it }
        }
        return null
    }

    private fun titleCase(value: String) = value.split(' ').joinToString(" ") { word ->
        word.lowercase(TURKISH).replaceFirstChar { it.titlecase(TURKISH) }
    }

    /**
     * Lowercase, without Turkish letters and punctuation: "Türkü & Halk" -> "turku halk".
     */
    fun normalize(value: String): String = value.lowercase(TURKISH)
        .map {
            when (it) {
                'ı', 'î' -> 'i'
                'ş' -> 's'
                'ğ' -> 'g'
                'ü', 'û' -> 'u'
                'ö' -> 'o'
                'ç' -> 'c'
                'â' -> 'a'
                else -> it
            }
        }
        .joinToString("")
        .replace(Regex("[^a-z0-9&+-]+"), " ")
        .trim()

    private val PROVINCES = listOf(
        "Adana", "Adıyaman", "Afyonkarahisar", "Ağrı", "Aksaray", "Amasya", "Ankara", "Antalya",
        "Ardahan", "Artvin", "Aydın", "Balıkesir", "Bartın", "Batman", "Bayburt", "Bilecik",
        "Bingöl", "Bitlis", "Bolu", "Burdur", "Bursa", "Çanakkale", "Çankırı", "Çorum",
        "Denizli", "Diyarbakır", "Düzce", "Edirne", "Elazığ", "Erzincan", "Erzurum",
        "Eskişehir", "Gaziantep", "Giresun", "Gümüşhane", "Hakkari", "Hatay", "Iğdır",
        "Isparta", "İstanbul", "İzmir", "Kahramanmaraş", "Karabük", "Karaman", "Kars",
        "Kastamonu", "Kayseri", "Kilis", "Kırıkkale", "Kırklareli", "Kırşehir", "Kocaeli",
        "Konya", "Kütahya", "Malatya", "Manisa", "Mardin", "Mersin", "Muğla", "Muş",
        "Nevşehir", "Niğde", "Ordu", "Osmaniye", "Rize", "Sakarya", "Samsun", "Şanlıurfa",
        "Siirt", "Sinop", "Şırnak", "Sivas", "Tekirdağ", "Tokat", "Trabzon", "Tunceli", "Uşak",
        "Van", "Yalova", "Yozgat", "Zonguldak",
    )

    /** Other names people use for some provinces */
    private val ALIASES = mapOf(
        "afyon" to "Afyonkarahisar",
        "maras" to "Kahramanmaraş",
        "urfa" to "Şanlıurfa",
        "antep" to "Gaziantep",
        "icel" to "Mersin",
        "izmit" to "Kocaeli",
        "adapazari" to "Sakarya",
        "antakya" to "Hatay",
        "istanbul" to "İstanbul",
        "izmir" to "İzmir",
    )

    /** Province names that are also common words, not trusted in station names */
    private val AMBIGUOUS_NAMES = setOf("batman", "van", "mus", "ordu", "kars", "bolu", "rize")

    private val PROVINCES_BY_KEY: Map<String, String> =
        PROVINCES.associateBy { normalize(it) } + ALIASES
}
