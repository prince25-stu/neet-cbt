package io.github.prince25stu.bephaedra

/**
 * Text rules for Focus mode's adult / private filter.
 * - Adult words and sites: blocked anywhere while Focus mode is on.
 * - Girl / women words and girls' names: blocked in searches and AI chats, unless the text looks like a
 *   study question (physics, chemistry, biology…), e.g. "A girl throws a ball at 10 m/s…".
 * Matching is by whole words, so "sita" does not match "necessitate".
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
    private val GIRL_WORDS = listOf(
        "girl", "girls", "girlfriend", "girlfriends", "gf", "ladki", "ladkiyan", "ladkiya", "ladkiyon", "larki", "larkiyan",
        "larkiyon", "mahila", "mahilaye", "mahilayen", "mahilaon", "aurat", "auraten", "auraton", "woman", "women", "lady",
        "ladies", "aunty", "aunties", "bhabhi", "bhabi", "heroine", "heroines", "actress", "actresses", "babe", "bae",
        "kudi", "kudiyan", "chhori", "chhokri", "crush", "dulhan", "cute girl", "beautiful girl", "pretty girl",
        "लड़की", "लड़कियां", "लड़कियों", "लड़कियाँ", "महिला", "महिलाएं", "औरत", "गर्लफ्रेंड", "भाभी", "आंटी", "हीरोइन",
    )
    /** common girls' names and actresses (words that are also everyday Hindi words, like diya or sapna, are left out) */
    val NAMES = listOf(
        "aaradhya", "aditi", "aishwarya", "aisha", "akanksha", "alia", "aliya", "amrita", "ananya", "anika", "anjali", "ankita",
        "anushka", "anusha", "aparna", "archana", "arpita", "avni", "ayesha", "bhavna", "bhumi", "chitra", "deepika", "deepti",
        "disha", "divya", "ekta", "fatima", "garima", "geeta", "gunjan", "hema", "hina", "isha", "ishita", "ishika", "janhvi",
        "jasmine", "juhi", "kajal", "kareena", "karishma", "katrina", "kavita", "khushboo", "kiara", "kirti", "kriti", "kritika",
        "madhuri", "mahi", "malvika", "manisha", "meera", "megha", "mehak", "monika", "mrunal", "muskan", "nandini", "neha",
        "nidhi", "nikita", "nisha", "nora", "nupur", "palak", "pallavi", "parineeti", "payal", "pooja", "prachi", "pragya",
        "pranjal", "pratibha", "preeti", "priya", "priyanka", "radhika", "rakhi", "rashmi", "rashmika", "ritika", "riya", "ruchi",
        "rupali", "sakshi", "saloni", "samantha", "sana", "sanjana", "sara", "shalini", "shilpa", "shivani", "shraddha",
        "shreya", "shruti", "simran", "sneha", "sonakshi", "sonali", "sonam", "sonia", "srishti", "sunny leone", "suhana",
        "sushmita", "swati", "taapsee", "tamanna", "tamannaah", "tanvi", "tanya", "tripti", "triptii", "urfi", "urvashi",
        "vaani", "vaishnavi", "vidya", "yami", "zara", "zoya", "kangana", "shehnaaz", "avneet", "jannat", "anveshi", "poonam",
        "nushrratt", "esha", "huma", "bhumika", "shanaya", "khushi kapoor", "sara ali khan", "mouni", "hansika", "keerthy",
        "sai pallavi", "pooja hegde", "rakul", "raashii", "nayanthara", "trisha", "anupama", "sreeleela", "krithi", "nabha",
    )
    val AI_APPS = setOf(
        "com.openai.chatgpt", "com.google.android.apps.bard", "com.microsoft.copilot", "ai.perplexity.app.android",
        "com.anthropic.claude", "com.deepseek.chat", "ai.x.grok", "com.google.android.googlequicksearchbox",
        "com.character.ai", "ai.character.app", "com.meta.ai", "com.mistral.chat", "com.moonshot.kimichat",
    )
    /** apps whose search boxes are checked for girl words / names */
    val SEARCH_APPS = setOf(
        FocusService.YT, "com.instagram.android", "com.facebook.katana", "com.facebook.lite", "com.snapchat.android",
        "com.pinterest", "com.twitter.android", "com.reddit.frontpage", "in.mohalla.sharechat", "in.mohalla.video",
        "com.eterno.shortvideos", "com.google.android.apps.photos", "com.zhiliaoapp.musically", "com.ss.android.ugc.trill",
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

    fun girl(text: String, extraNames: Collection<String>): String? =
        wordMatch(text, GIRL_WORDS) ?: wordMatch(text, NAMES) ?: wordMatch(text, extraNames)

    private val QUESTION = Regex(
        "(?i)\\b(find|calculate|determine|compute|evaluate|derive|prove|explain|define|which of the following|assertion|" +
            "statement|correct option|incorrect|mcq|numerical|formula|equation|reaction|mechanism|velocity|acceleration|" +
            "momentum|voltage|resistance|frequency|wavelength|kinetic energy|potential energy|centripetal|" +
            "mole|molar|molarity|enzyme|chromosome|gene|genes|genotype|phenotype|organism|species|hormone|ovary|ovum|" +
            "menstrual|gamete|zygote|embryo|inheritance|pedigree|daltonism|haemophilia|colour blind|" +
            "throws|thrown|projected|incline|pulley|displacement)\\b|" +
            "\\d+(\\.\\d+)?\\s*(m/s|m|cm|km|kg|g|s|n|j|w|v|a|mol|k|°c|ml|l|hz|ohm|Ω)\\b"
    )

    /** a genuine study question / study text (then girl words and names are fine) */
    fun looksLikeStudy(text: String): Boolean = StudyFilter.isStudy(text, emptySet()) || QUESTION.containsMatchIn(text)
}
