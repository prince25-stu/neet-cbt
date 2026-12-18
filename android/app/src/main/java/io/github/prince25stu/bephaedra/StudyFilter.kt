package io.github.prince25stu.bephaedra

/**
 * Decides whether a YouTube video is NEET/JEE study material from its title and channel name.
 * It is a word list, not an AI: a title needs at least one study word (or a known coaching channel).
 */
object StudyFilter {
    private val TERMS = listOf(
        // exams & study words
        "neet", "jee", "iit", "aiims", "ncert", "cbse", "board exam", "pyq", "pyqs", "previous year",
        "mock test", "allen kota", "allen career", "allen neet", "allen jee", "motion kota", "motion jee", "motion neet", "chapter wise", "chapterwise", "questions practice", "pyq solving", "mole concept", "one shot", "oneshot", "revision", "lecture", "lectures", "class 11", "class 12", "class xi", "class xii",
        "11th", "12th", "numerical", "numericals", "mcq", "mcqs", "dpp",
        "derivation", "syllabus", "padhai",
        "jee main", "jee mains", "jee advanced", "neet ug", "dropper",
        // subjects
        "physics", "chemistry", "biology", "botany", "zoology", "maths", "mathematics", "math",
        // physics
        "units and dimensions", "vectors", "kinematics", "projectile", "laws of motion",
        "friction", "work energy", "circular motion", "centre of mass", "center of mass",
        "rotational", "torque", "moment of inertia", "gravitation", "elasticity", "viscosity",
        "surface tension", "calorimetry", "thermodynamics", "kinetic theory", "shm", "oscillation", "oscillations",
        "electrostatics", "electric field", "capacitor", "capacitance", "current electricity",
        "kirchhoff", "magnetism", "moving charges", "electromagnetic", "electromagnetic induction",
        "alternating current", "ray optics", "wave optics", "optics", "interference", "diffraction",
        "dual nature", "photoelectric", "nuclei", "radioactivity", "semiconductor", "semiconductors",
        "logic gates", "experimental physics", "error analysis",
        // chemistry
        "mole concept", "stoichiometry", "some basic concepts", "atomic structure", "quantum number",
        "periodic table", "periodicity", "chemical bonding", "hybridisation", "hybridization", "vsepr",
        "states of matter", "gaseous state", "thermochemistry", "chemical equilibrium", "ionic equilibrium", "equilibrium",
        "redox", "s block", "s-block", "p block", "p-block", "d block", "d-block", "f block", "goc",
        "general organic", "organic chemistry", "pw arjuna", "pw lakshya", "pw yakeen", "nuclear physics", "laws of inheritance", "principles of inheritance", "inorganic", "physical chemistry", "isomerism", "hydrocarbon", "hydrocarbons",
        "alkane", "alkene", "alkyne", "benzene", "haloalkane", "haloarene", "phenol",
        "aldehyde", "ketone", "carboxylic", "amine", "amines", "biomolecules", "polymer", "polymers", "solutions chemistry",
        "electrochemistry", "chemical kinetics", "kinetics", "surface chemistry", "coordination compound",
        "coordination compounds", "metallurgy", "salt analysis", "reaction mechanism", "named reactions", "iupac",
        // biology
        "cell cycle", "cell division", "mitosis", "meiosis", "biomolecule", "enzyme", "enzymes", "living world",
        "biological classification", "plant kingdom", "animal kingdom", "morphology", "anatomy", "structural organisation",
        "photosynthesis", "respiration", "plant growth", "body fluids", "circulation",
        "excretion", "locomotion", "neural control", "chemical coordination", "reproduction",
        "reproductive health", "human reproduction", "sexual reproduction", "genetics", "mendel",
        "molecular basis", "dna", "rna", "human health", "microbes", "biotechnology",
        "ecosystem", "ecology", "biodiversity", "organisms and populations", "physiology", "human physiology",
        "plant physiology", "transport in plants", "mineral nutrition",
        // maths (JEE)
        "algebra", "calculus", "integration", "differentiation", "continuity", "derivative", "derivatives",
        "matrices", "determinant", "determinants", "probability", "statistics", "trigonometry",
        "coordinate geometry", "straight line", "parabola", "ellipse", "hyperbola", "conic",
        "binomial", "permutation", "complex number", "complex numbers", "quadratic",
        "vector algebra", "3d geometry", "differential equation", "differential equations",
        // coaching channels (as they appear in channel names)
        "physics wallah", "physicswallah", "pw", "alakh pandey", "unacademy", "vedantu", "aakash",
        "etoos", "mohit tyagi", "competition wallah", "yakeen", "neetprep",
        "neet adda247", "adda247", "infinity learn", "sri chaitanya", "khan academy", "mathongo", "esaral", "apni kaksha",
        "nv sir", "sachin sir", "tamanna", "seep pahuja", "doubtnut", "learnohub", "magnet brains",
        // Hindi
        "भौतिकी", "रसायन", "जीव विज्ञान", "जीवविज्ञान", "गणित", "नीट", "कक्षा", "अध्याय", "प्रश्न", "पढ़ाई", "रसायन विज्ञान",
    )

    private val boundary = Regex("[^\\p{L}\\p{N}]+")

    /** whole-word match for short terms ("pw", "dna"), plain contains for long ones */
    private fun has(hay: String, words: Set<String>, t: String): Boolean =
        if (t.length <= 4 && !t.contains(' ')) t in words else hay.contains(t)

    fun isStudy(text: String, extra: Set<String>): Boolean {
        val hay = text.lowercase()
        val words = hay.split(boundary).filter { it.isNotEmpty() }.toSet()
        return TERMS.any { has(hay, words, it) } || extra.any { has(hay, words, it) }
    }
}

/** the first of [words] found in [text]: short words (≤ 3 letters) must stand alone, longer ones may be part of a word */
fun firstMatch(text: String, words: Collection<String>): String? {
    if (words.isEmpty()) return null
    val hay = text.lowercase()
    val tokens by lazy { hay.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }.toSet() }
    return words.firstOrNull { w -> if (w.length <= 3 && !w.contains(' ')) w in tokens else hay.contains(w) }
}
