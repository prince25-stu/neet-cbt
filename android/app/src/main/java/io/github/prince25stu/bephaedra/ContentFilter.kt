package io.github.prince25stu.bephaedra

/**
 * Adult and "girls" filter, by text only (pictures can't be seen; their captions can).
 *  - Explicit words: blocked in any app, always (no study exception).
 *  - Girl-related words: in browsers, the Google app and AI apps, a page is blocked when they outnumber
 *    the science / question words on it. So "A girl throws a ball at 20 m/s…" or a biology answer about
 *    the female reproductive system passes, a "girls photos" search does not.
 * Terms ending in '*' match as a word start; the rest match whole words or phrases.
 */
object ContentFilter {
    val AI_APPS = setOf(
        "com.openai.chatgpt", "com.google.android.apps.bard", "com.microsoft.copilot", "ai.perplexity.app.android",
        "com.anthropic.claude", "ai.x.grok", "com.deepseek.chat", "ai.character.app", "com.meta.ai", "com.quora.poe",
        "com.google.android.googlequicksearchbox",   // Google app: search and Gemini
    )

    private val EXPLICIT = listOf(
        "porn*", "pornhub", "xvideos", "xnxx", "xhamster", "redtube", "youporn", "brazzers", "onlyfans", "nsfw", "xxx",
        "hentai", "nudes", "nude pic*", "nude photo*", "nude video*", "naked girl*", "naked photo*", "naked video*",
        "boobs", "tits", "horny", "sexting", "sex video*", "sex chat*", "sex stor*", "sex scene*", "hot sex", "desi sex",
        "bhabhi sex", "aunty sex", "sexy video*", "sexy photo*", "sexy pic*", "sexy girl*", "sexy dance", "hot girl*",
        "hot bhabhi", "hot aunty", "hot scene*", "hot video*", "milf", "camgirl*", "cam girl*", "call girl*", "escort*",
        "erotic*", "lingerie", "kamasutra", "18+ video*", "adult video*", "adult content", "adult movie*", "masturbat*",
        "orgasm*", "blowjob*", "fuck*", "pussy", "dick pic*", "rule34", "rule 34", "chudai", "chudi", "lund", "randi",
        "nangi", "sexy", "अश्लील", "नंगी", "सेक्सी", "चुदाई",
    )

    private val GIRLS = listOf(
        "girl", "girls", "girlfriend", "gf", "ladki", "ladkiyan", "ladkiyon", "larki", "larkiyan", "mahila", "mahilaye",
        "aurat", "auraten", "women", "woman", "bhabhi", "aunty", "actress*", "heroine*", "babe", "crush", "dating",
        "kiss*", "romance", "romantic", "hottie", "bikini",
        "लड़की", "लड़कियां", "लड़कियों", "महिला", "औरत", "गर्लफ्रेंड",
    )

    /** words that show a page or answer is about a question / science */
    private val SCIENCE = listOf(
        "mass", "velocity", "speed", "acceleration", "force", "friction", "energy", "momentum", "displacement", "distance",
        "height", "time period", "kg", "m/s", "km/h", "newton*", "joule*", "watt*", "current", "resistance", "voltage",
        "charge", "field", "lens", "mirror", "refraction", "wavelength", "frequency", "gravity", "projectile", "ball",
        "mole*", "molar*", "ph", "acid*", "base", "salt", "reaction*", "compound*", "element*", "atom*", "molecul*", "bond*",
        "oxidation", "reduction", "cell*", "tissue*", "gene*", "chromosom*", "dna", "rna", "protein*", "enzyme*", "hormon*",
        "ovary", "ovaries", "ovum", "oogenesis", "menstrua*", "pregnan*", "fertili*", "zygote", "embryo*", "offspring",
        "inherit*", "genotype*", "phenotype*", "dominant", "recessive", "puberty", "reproducti*", "gamete*", "probability",
        "ratio", "percentage", "calculate*", "find", "solve*", "answer*", "option*", "correct", "incorrect", "statement*",
        "assertion", "question*", "mcq*", "explain*", "solution*", "physics", "chemistry", "biology", "botany", "zoology",
        "neet", "jee", "ncert", "class 11", "class 12", "chapter", "equation*", "formula*", "value", "unit*",
    )

    private fun regex(terms: List<String>): Regex {
        val alt = terms.sortedByDescending { it.length }.joinToString("|") { t ->
            if (t.endsWith("*")) Regex.escape(t.dropLast(1)) + "[\\p{L}\\p{M}]*" else Regex.escape(t)
        }
        return Regex("(?<![\\p{L}\\p{M}\\p{N}])(?:$alt)(?![\\p{L}\\p{M}\\p{N}])", RegexOption.IGNORE_CASE)
    }

    private val explicitRe = regex(EXPLICIT)
    private val girlsRe = regex(GIRLS)
    private val scienceRe = regex(SCIENCE)

    /** the reason to block [text], or null. [web]: a browser, the Google app or an AI app */
    fun check(text: String, web: Boolean, adult: Boolean, girls: Boolean): String? {
        if (adult) explicitRe.find(text)?.let { return "Adult content band hai\n“${it.value.lowercase()}” Focus mode mein blocked hai" }
        if (girls && web) {
            val g = girlsRe.findAll(text).count()
            if (g >= 2) {
                val s = scienceRe.findAll(text).count()
                if (s < g) return "Ye search / content band hai\nPadhai ke sawal chalenge, baaki nahi"
            }
        }
        return null
    }

    /** for the Jaanch line */
    fun counts(text: String) = "girl:${girlsRe.findAll(text).count()} science:${scienceRe.findAll(text).count()}"
}
