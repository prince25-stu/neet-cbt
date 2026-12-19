package io.github.prince25stu.bephaedra

/**
 * Focus mode's adult content filter: adult words and sites are blocked in every app while Focus mode
 * is on (there is no switch for it). Words match whole words only, so "sexton" is not "sex".
 */
object ContentFilter {
    /** whole words / phrases */
    private val ADULT_WORDS = listOf(
        "porn", "porno", "pornography", "xxx", "nsfw", "nude", "nudes", "nudity", "sexy", "sex video", "sex videos", "sex chat",
        "sexting", "sex scene", "sex story", "sex stories", "hot girl", "hot girls", "hot video", "hot videos", "hot scene",
        "hot aunty", "hot bhabhi", "desi bhabhi", "bhabhi sex", "aunty sex", "boobs", "boob", "tits", "titties", "hentai",
        "milf", "blowjob", "handjob", "erotic", "erotica", "fetish", "lingerie", "strip club", "stripper", "camgirl", "cam girl",
        "escort", "escorts", "call girl", "call girls", "hookup", "onlyfans", "only fans", "kamasutra", "leaked video",
        "viral mms", "18+", "adult video", "adult videos", "adult movie", "bold scene", "bold scenes", "web series hot",
        "chudai", "lund", "randi", "gaand", "bhosda", "bhosdi", "chusna",
        "nangi", "nanga", "sexy video", "sexi", "bf video", "bp video", "blue film",
        "चुदाई", "सेक्सी", "सेक्स वीडियो", "नंगी", "पोर्न", "चूत", "लंड", "रंडी",
    )
    /** parts of words (site names inside URLs) */
    private val ADULT_PARTS = listOf(
        "pornhub", "xvideos", "xnxx", "xhamster", "redtube", "youporn", "brazzers", "chaturbate", "stripchat", "spankbang",
        "eporner", "onlyfans", "fapello", "desi49", "desi52", "masahub", "hqporner", "rule34", "nhentai", "porn",
    )
    private val splitter = Regex("[^\\p{L}\\p{N}+]+")

    /** the first of [list] in [text] as a whole word or phrase */
    fun wordMatch(text: String, list: Collection<String>): String? {
        if (list.isEmpty()) return null
        val norm = " " + text.lowercase().split(splitter).filter { it.isNotEmpty() }.joinToString(" ") + " "
        return list.firstOrNull { w ->
            val k = " " + w.lowercase().split(splitter).filter { it.isNotEmpty() }.joinToString(" ") + " "
            k.isNotBlank() && norm.contains(k)
        }
    }

    fun adult(text: String): String? {
        val low = text.lowercase()
        return ADULT_PARTS.firstOrNull { low.contains(it) } ?: wordMatch(text, ADULT_WORDS)
    }
}
