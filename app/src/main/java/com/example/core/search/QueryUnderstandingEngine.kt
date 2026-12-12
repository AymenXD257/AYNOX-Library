package com.example.core.search

import com.example.core.model.BookItem
import com.example.core.model.LanguageFilter
import com.example.core.model.SearchField
import com.example.core.model.SearchQuery

enum class QueryIntent(val labelEn: String, val labelAr: String, val labelFr: String) {
  SPECIFIC_BOOK("Specific Book", "كتاب محدد", "Livre spécifique"),
  UNIVERSITY_COURSE("University Course", "مقرر جامعي", "Cours universitaire"),
  MATHEMATICAL_SUBJECT("Mathematics", "موضوع رياضي", "Mathématiques"),
  PROGRAMMING_TOPIC("Programming & CS", "البرمجة والحاسوب", "Programmation & Info"),
  AUTHOR("Author", "مؤلف", "Auteur"),
  GENERAL_EDUCATIONAL("Educational Resource", "مصدر تعليمي", "Ressource éducative"),
}

enum class SearchDomain {
  MATHEMATICS,
  COMPUTER_SCIENCE,
  PHYSICS_ENGINEERING,
  BIOMED_HEALTH,
  ARABIC_CLASSICAL_LITERATURE,
  ISLAMIC_HERITAGE,
  LITERATURE,
  HISTORY_HUMANITIES,
  GENERAL,
}

data class QueryUnderstanding(
  val originalQuery: String,
  val normalizedOriginal: String,
  val correctedQuery: String,
  val normalizedCorrected: String,
  val suggestedCorrection: String?,
  val correctionConfidence: Float,
  val shouldAutoApplyCorrection: Boolean,
  val effectiveQuery: String,
  val normalizedEffective: String,
  val providerDispatchQuery: String,
  val intent: QueryIntent,
  val domain: SearchDomain,
  val detectedLanguageCode: String?,
  val distinctiveTerms: List<String>,
  val levelTokens: List<String>,
  val canonicalTitles: List<String>,
  val expectedAuthorTokens: List<String>,
  val subjectSynonyms: List<String>,
  val conflictingDomainKeywords: Set<String>,
)

/**
 * Lightweight, zero-dependency multilingual query understanding, spelling correction,
 * course/acronym resolution, and intent classification engine (EN / FR / AR).
 */
object QueryUnderstandingEngine {

  private val WHITESPACE_REGEX = Regex("\\s+")

  private data class DictionaryEntry(
    val canonicalDisplay: String,
    val normalized: String = SearchTextNormalizer.normalize(canonicalDisplay),
    val domain: SearchDomain = SearchDomain.GENERAL,
    val isFrench: Boolean = false,
  )

  private data class CourseKnowledgeProfile(
    val id: String,
    val triggerPhrases: Set<String>,
    val intent: QueryIntent,
    val domain: SearchDomain,
    val detectedLanguageCode: String?,
    val providerDispatchQuery: String,
    val canonicalTitles: List<String>,
    val expectedAuthorTokens: List<String> = emptyList(),
    val subjectSynonyms: List<String> = emptyList(),
  )

  private data class QueryCacheKey(
    val raw: String,
    val field: SearchField,
    val language: LanguageFilter,
    val categoryFilter: String,
    val authorFilter: String,
    val bypassCorrection: Boolean,
  )

  private val analysisCache: MutableMap<QueryCacheKey, QueryUnderstanding> =
    java.util.Collections.synchronizedMap(
      object : java.util.LinkedHashMap<QueryCacheKey, QueryUnderstanding>(64, 0.75f, true) {
        override fun removeEldestEntry(
          eldest: MutableMap.MutableEntry<QueryCacheKey, QueryUnderstanding>,
        ): Boolean = size > 64
      },
    )

  fun clearCaches() {
    analysisCache.clear()
  }

  // Explicit high-precision typo overrides before fuzzy dictionary lookup
  private val exactTypoMap: Map<String, Pair<String, Float>> =
    mapOf(
      "algeber" to ("Algebra" to 0.96f),
      "algebre" to ("Algèbre" to 0.94f), // accented canonical suggestion if mistyped as algebr/algbre
      "algebr" to ("Algebra" to 0.92f),
      "algbre" to ("Algèbre" to 0.92f),
      "algibra" to ("Algebra" to 0.95f),
      "algebtra" to ("Algebra" to 0.94f),
      "alegbra" to ("Algebra" to 0.95f),
      "mathamatics" to ("Mathematics" to 0.96f),
      "mathematcs" to ("Mathematics" to 0.95f),
      "mathmatics" to ("Mathematics" to 0.95f),
      "mathematiques" to ("Mathématiques" to 0.90f),
      "mathmatiques" to ("Mathématiques" to 0.94f),
      "anlyse" to ("Analyse" to 0.95f),
      "analys" to ("Analyse" to 0.88f),
      "analize" to ("Analysis" to 0.90f),
      "calculs" to ("Calculus" to 0.93f),
      "calclus" to ("Calculus" to 0.94f),
      "calcullus" to ("Calculus" to 0.95f),
      "linar" to ("Linear" to 0.94f),
      "lineair" to ("Linéaire" to 0.90f),
      "progrmming" to ("Programming" to 0.96f),
      "programing" to ("Programming" to 0.95f),
      "programation" to ("Programmation" to 0.93f),
      "algoritm" to ("Algorithms" to 0.94f),
      "algoritms" to ("Algorithms" to 0.95f),
      "algoritme" to ("Algorithme" to 0.94f),
      "algoritmes" to ("Algorithmes" to 0.95f),
      "algorithmeque" to ("Algorithmique" to 0.95f),
      "algorithmique" to ("Algorithmique" to 0.95f),
      "algorthms" to ("Algorithms" to 0.95f),
      "phyton" to ("Python" to 0.94f),
      "pyhton" to ("Python" to 0.95f),
      "physics" to ("Physics" to 0.96f),
      "physic" to ("Physics" to 0.86f),
      "physisc" to ("Physics" to 0.95f),
      "physiscs" to ("Physics" to 0.95f),
      "fisics" to ("Physics" to 0.94f),
      "fysics" to ("Physics" to 0.94f),
      "databse" to ("Database" to 0.94f),
      "databses" to ("Databases" to 0.94f),
      "mechanique" to ("Mécanique" to 0.93f),
      "thermodinamics" to ("Thermodynamics" to 0.95f),
      "filosofy" to ("Philosophy" to 0.94f),
      "philosofy" to ("Philosophy" to 0.95f),
      "geometrie" to ("Géométrie" to 0.90f),
      "geomtry" to ("Geometry" to 0.94f),
      "probablity" to ("Probability" to 0.95f),
      "statstics" to ("Statistics" to 0.95f),
      "topolgy" to ("Topology" to 0.94f),
      "diferential" to ("Differential" to 0.94f),
      "structurs" to ("Structures" to 0.94f),
      "architecure" to ("Architecture" to 0.95f),
      "khaldoon" to ("Khaldun" to 0.92f),
      "muqadimah" to ("Muqaddimah" to 0.94f),
      "mukadimah" to ("Muqaddimah" to 0.92f),
      // Arabic common orthographic variations/typos
      "برمجه" to ("برمجة" to 0.88f),
      "البرمجه" to ("البرمجة" to 0.88f),
      "مقدمه" to ("مقدمة" to 0.88f),
      "هندسه" to ("هندسة" to 0.88f),
      "فيزيا" to ("فيزياء" to 0.92f),
      "رياضايت" to ("رياضيات" to 0.94f),
      "خوارزمات" to ("خوارزميات" to 0.94f),
      "الاندلس" to ("الأندلس" to 0.86f),
    )

  // Valid vocabulary words across EN / FR / AR that should NEVER be "corrected" into another word
  private val protectedVocabulary: Set<String> =
    setOf(
      "algebra", "algebre", "analyse", "analysis", "analyses", "calculus", "calcul", "linear", "lineaire", "mathematics",
      "math", "maths", "mathematiques", "geometry", "geometrie", "topology", "probability", "probabilites",
      "statistics", "statistiques", "logic", "logique", "differential", "equations", "number", "theory",
      "programming", "programmation", "algorithm", "algorithms", "algorithme", "algorithmes", "algorithmique",
      "data", "structures", "donnees", "computer", "science", "informatique", "python", "java", "kotlin",
      "c", "cpp", "sql", "js", "ts", "rust", "systems", "operating", "database", "databases", "bases",
      "clean", "architecture", "design", "patterns", "physics", "physique", "quantum", "quantique",
      "mechanics", "mecanique", "thermodynamics", "chemistry", "chimie", "biology", "biologie", "medicine",
      "medical", "history", "histoire", "philosophy", "philosophie", "literature", "litterature", "poetry",
      "roman", "novel", "fiction", "arabic", "arabe", "french", "francais", "english", "anglais",
      "quran", "hadith", "fiqh", "exo7", "asd", "asd1", "asd2", "cs", "cs50", "ai", "ml", "mit", "openstax",
      "intro", "introduction", "introductory", "elementary", "prealgebra", "college", "advanced", "discrete",
      "complex", "real", "numerical", "austen", "hugo", "khaldun", "muqaddimah", "prolegomena", "miserables",
      "republic", "odyssey", "trigonometry", "trigonometrie", "matrices", "vector", "spaces", "finite",
      "bibmath", "culturemath", "oeis", "dlmf", "mpsi", "pcsi", "ptsi", "capes", "agregation", "bts",
      "seconde", "expertes", "oral", "corriges", "corrige", "exercices", "exercice", "problemes", "probleme",
      "formulaire", "dictionnaire", "biographies", "cryptographie", "automatismes", "enigmes", "dossiers",
      "suites", "series", "limites", "continuite", "derivees", "derivee", "integrales", "integrale",
      "determinants", "vecteurs", "espaces", "vectoriels", "reduction", "topologie", "arithmetique",
      "combinatoire", "denombrement", "graphes", "graphe", "ensembles", "fonctions", "fonction",
      "polynomials", "polynomes", "complexes", "galois", "cauchy", "riemann", "lebesgue", "fourier",
      "laplace", "ode", "pde", "convex", "optimization", "optimisation", "combinatorics", "graph",
      "proof", "proofs", "set", "sets",
      "برمجة", "البرمجة", "خوارزميات", "الخوارزميات", "رياضيات", "الرياضيات", "جبر", "الجبر",
      "تحليل", "التحليل", "تفاضل", "التفاضل", "تكامل", "التكامل", "هندسة", "الهندسة", "فيزياء", "الفيزياء",
      "تاريخ", "التاريخ", "ادب", "الادب", "فلسفة", "الفلسفة", "مقدمة", "المقدمة", "ابن", "خلدون",
      "قران", "القران", "حديث", "تفسير", "فقه", "علوم", "الحاسوب", "حاسوب", "بيانات", "هياكل",
      "منطق", "احتمالات", "الاحتمالات", "احصاء", "الاحصاء", "قواعد", "مصفوفات", "الخطي",
    )

  private val academicVocabulary: List<DictionaryEntry> =
    listOf(
      DictionaryEntry("Algebra", domain = SearchDomain.MATHEMATICS),
      DictionaryEntry("Algèbre", domain = SearchDomain.MATHEMATICS, isFrench = true),
      DictionaryEntry("Analyse", domain = SearchDomain.MATHEMATICS, isFrench = true),
      DictionaryEntry("Analysis", domain = SearchDomain.MATHEMATICS),
      DictionaryEntry("Calculus", domain = SearchDomain.MATHEMATICS),
      DictionaryEntry("Mathematics", domain = SearchDomain.MATHEMATICS),
      DictionaryEntry("Mathématiques", domain = SearchDomain.MATHEMATICS, isFrench = true),
      DictionaryEntry("Linear", domain = SearchDomain.MATHEMATICS),
      DictionaryEntry("Linéaire", domain = SearchDomain.MATHEMATICS, isFrench = true),
      DictionaryEntry("Geometry", domain = SearchDomain.MATHEMATICS),
      DictionaryEntry("Géométrie", domain = SearchDomain.MATHEMATICS, isFrench = true),
      DictionaryEntry("Topology", domain = SearchDomain.MATHEMATICS),
      DictionaryEntry("Probability", domain = SearchDomain.MATHEMATICS),
      DictionaryEntry("Statistics", domain = SearchDomain.MATHEMATICS),
      DictionaryEntry("Differential", domain = SearchDomain.MATHEMATICS),
      DictionaryEntry("Equations", domain = SearchDomain.MATHEMATICS),
      DictionaryEntry("Trigonometry", domain = SearchDomain.MATHEMATICS),
      DictionaryEntry("Discrete", domain = SearchDomain.MATHEMATICS),
      DictionaryEntry("Algorithms", domain = SearchDomain.COMPUTER_SCIENCE),
      DictionaryEntry("Algorithmique", domain = SearchDomain.COMPUTER_SCIENCE, isFrench = true),
      DictionaryEntry("Programming", domain = SearchDomain.COMPUTER_SCIENCE),
      DictionaryEntry("Programmation", domain = SearchDomain.COMPUTER_SCIENCE, isFrench = true),
      DictionaryEntry("Structures", domain = SearchDomain.COMPUTER_SCIENCE),
      DictionaryEntry("Computer", domain = SearchDomain.COMPUTER_SCIENCE),
      DictionaryEntry("Informatique", domain = SearchDomain.COMPUTER_SCIENCE, isFrench = true),
      DictionaryEntry("Software", domain = SearchDomain.COMPUTER_SCIENCE),
      DictionaryEntry("Architecture", domain = SearchDomain.COMPUTER_SCIENCE),
      DictionaryEntry("Python", domain = SearchDomain.COMPUTER_SCIENCE),
      DictionaryEntry("Databases", domain = SearchDomain.COMPUTER_SCIENCE),
      DictionaryEntry("Physics", domain = SearchDomain.PHYSICS_ENGINEERING),
      DictionaryEntry("Physique", domain = SearchDomain.PHYSICS_ENGINEERING, isFrench = true),
      DictionaryEntry("Quantum", domain = SearchDomain.PHYSICS_ENGINEERING),
      DictionaryEntry("Mechanics", domain = SearchDomain.PHYSICS_ENGINEERING),
      DictionaryEntry("Thermodynamics", domain = SearchDomain.PHYSICS_ENGINEERING),
      DictionaryEntry("Philosophy", domain = SearchDomain.HISTORY_HUMANITIES),
      DictionaryEntry("Philosophie", domain = SearchDomain.HISTORY_HUMANITIES, isFrench = true),
      DictionaryEntry("History", domain = SearchDomain.HISTORY_HUMANITIES),
      DictionaryEntry("Literature", domain = SearchDomain.LITERATURE),
      DictionaryEntry("Biology", domain = SearchDomain.BIOMED_HEALTH),
      DictionaryEntry("Chemistry", domain = SearchDomain.PHYSICS_ENGINEERING),
      DictionaryEntry("Economics", domain = SearchDomain.HISTORY_HUMANITIES),
      DictionaryEntry("برمجة", domain = SearchDomain.COMPUTER_SCIENCE),
      DictionaryEntry("خوارزميات", domain = SearchDomain.COMPUTER_SCIENCE),
      DictionaryEntry("رياضيات", domain = SearchDomain.MATHEMATICS),
      DictionaryEntry("تحليل", domain = SearchDomain.MATHEMATICS),
      DictionaryEntry("مقدمة", domain = SearchDomain.ARABIC_CLASSICAL_LITERATURE),
      DictionaryEntry("خلدون", domain = SearchDomain.ARABIC_CLASSICAL_LITERATURE),
      DictionaryEntry("تاريخ", domain = SearchDomain.HISTORY_HUMANITIES),
      DictionaryEntry("فلسفة", domain = SearchDomain.HISTORY_HUMANITIES),
      DictionaryEntry("فيزياء", domain = SearchDomain.PHYSICS_ENGINEERING),
    )

  private val courseKnowledgeBase: List<CourseKnowledgeProfile> =
    listOf(
      CourseKnowledgeProfile(
        id = "course_algebra_1",
        triggerPhrases = setOf(
          "algebra 1", "algebre 1", "cours algebre 1", "algebra1", "algebre1",
          "college algebra", "elementary algebra", "introductory algebra",
          "الجبر 1", "جبر 1", "جبر1", "الجبر1", "مبادئ الجبر", "اساسيات الجبر",
        ),
        intent = QueryIntent.UNIVERSITY_COURSE,
        domain = SearchDomain.MATHEMATICS,
        detectedLanguageCode = null,
        providerDispatchQuery = "Algebra",
        canonicalTitles = listOf(
          "algebra 1", "algebra i", "introductory algebra", "elementary algebra", "prealgebra",
          "beginning algebra", "college algebra", "intermediate algebra", "fundamental algebra",
          "algebre 1", "algebre i", "cours algebre 1", "algebre generale", "exo7 algebre",
          "الجبر 1", "جبر 1", "مبادئ الجبر", "اساسيات الجبر", "مدخل الي الجبر",
        ),
        subjectSynonyms = listOf(
          "algebra", "algebre", "elementary algebra", "introductory algebra", "linear equations",
          "polynomials", "sets and logic", "group theory", "الجبر", "جبر", "معادلات خطيه",
        ),
      ),
      CourseKnowledgeProfile(
        id = "course_analyse_1",
        triggerPhrases = setOf(
          "analyse 1", "analyse1", "analysis 1", "analysis1", "mathematical analysis 1", "real analysis 1", "cours analyse 1",
          "التحليل 1", "تحليل 1", "التحليل1", "تحليل1", "التحليل الرياضي 1", "التحليل الحقيقي 1",
        ),
        intent = QueryIntent.UNIVERSITY_COURSE,
        domain = SearchDomain.MATHEMATICS,
        detectedLanguageCode = null,
        providerDispatchQuery = "Analyse",
        canonicalTitles = listOf(
          "analyse 1", "analyse i", "cours analyse 1", "analyse mathematique", "analyse reelle",
          "analysis 1", "calculus 1", "calculus volume 1", "calculus i", "mathematical analysis", "principles of mathematical analysis",
          "real analysis", "single variable calculus", "differential and integral calculus", "exo7 analyse",
          "التحليل 1", "تحليل 1", "التحليل الرياضي", "التحليل الحقيقي",
        ),
        subjectSynonyms = listOf(
          "analyse", "analysis", "calculus", "suites", "limites", "continuite", "derivees",
          "integrales", "real analysis", "sequences", "series", "تحليل", "التحليل", "نهايات",
        ),
      ),
      CourseKnowledgeProfile(
        id = "course_calculus_1",
        triggerPhrases = setOf(
          "calculus 1", "calculus i", "calculus volume 1", "calc 1",
          "calcul 1", "calcul differentiel", "التفاضل والتكامل 1", "تفاضل وتكامل 1", "حسبان 1",
        ),
        intent = QueryIntent.UNIVERSITY_COURSE,
        domain = SearchDomain.MATHEMATICS,
        detectedLanguageCode = null,
        providerDispatchQuery = "Calculus Volume 1",
        canonicalTitles = listOf(
          "calculus 1", "calculus volume 1", "calculus i", "single variable calculus",
          "introductory calculus", "essential calculus", "differential calculus",
          "analyse 1", "calcul 1", "mathematical analysis",
          "التفاضل والتكامل", "التفاضل والتكامل 1", "حسبان 1",
        ),
        subjectSynonyms = listOf(
          "calculus", "limits", "derivatives", "integrals", "differential calculus",
          "mathematical analysis", "analyse", "calcul", "تفاضل", "تكامل",
        ),
      ),
      CourseKnowledgeProfile(
        id = "course_linear_algebra",
        triggerPhrases = setOf(
          "linear algebra", "linear algebra 1", "algebre lineaire", "algebre lineaire 1",
          "الجبر الخطي", "الجبر الخطي 1", "جبر خطي",
        ),
        intent = QueryIntent.MATHEMATICAL_SUBJECT,
        domain = SearchDomain.MATHEMATICS,
        detectedLanguageCode = null,
        providerDispatchQuery = "Linear Algebra",
        canonicalTitles = listOf(
          "linear algebra", "linear algebra 1", "introduction to linear algebra", "linear algebra done right",
          "numerical linear algebra", "elementary linear algebra", "algebre lineaire", "algebre lineaire 1",
          "matrices and vector spaces", "الجبر الخطي", "الجبر الخطي 1", "مبادئ الجبر الخطي",
        ),
        subjectSynonyms = listOf(
          "linear algebra", "algebre lineaire", "matrices", "vector spaces", "eigenvalues",
          "eigenvectors", "determinants", "linear transformations", "الجبر الخطي", "مصفوفات",
        ),
      ),
      CourseKnowledgeProfile(
        id = "course_bibmath_prepa",
        triggerPhrases = setOf(
          "math sup", "maths sup", "mpsi", "pcsi", "ptsi", "math spe", "maths spe", "mp", "psi",
        ),
        intent = QueryIntent.UNIVERSITY_COURSE,
        domain = SearchDomain.MATHEMATICS,
        detectedLanguageCode = "fr",
        providerDispatchQuery = "Math Sup",
        canonicalTitles = listOf(
          "math sup", "mpsi", "pcsi", "math spe", "analyse mpsi", "algebre mpsi", "reduction des endomorphismes",
          "espaces euclidiens", "suites et series", "exercices corriges",
        ),
        subjectSynonyms = listOf(
          "mpsi", "pcsi", "math sup", "math spe", "analyse", "algebre", "geometrie", "exercices", "problemes",
        ),
      ),
      CourseKnowledgeProfile(
        id = "course_bibmath_concours",
        triggerPhrases = setOf(
          "capes", "capes mathematiques", "capes maths", "agregation", "agregation interne",
          "grand oral", "maths expertes", "automatismes",
        ),
        intent = QueryIntent.UNIVERSITY_COURSE,
        domain = SearchDomain.MATHEMATICS,
        detectedLanguageCode = "fr",
        providerDispatchQuery = "CAPES",
        canonicalTitles = listOf(
          "capes", "agregation interne", "maths expertes", "grand oral", "annales", "lecons", "automatismes",
        ),
        subjectSynonyms = listOf(
          "capes", "agregation", "annales", "lecons", "exercices", "problemes", "arithmetique", "analyse",
        ),
      ),
      CourseKnowledgeProfile(
        id = "course_french_math_exercises",
        triggerPhrases = setOf(
          "exercices corriges", "exercices corriges analyse", "exercices corriges d'analyse",
          "exercices corriges algebre", "exercices corriges d'algebre", "bibliotheque d'exercices", "problemes corriges",
        ),
        intent = QueryIntent.MATHEMATICAL_SUBJECT,
        domain = SearchDomain.MATHEMATICS,
        detectedLanguageCode = "fr",
        providerDispatchQuery = "exercices corrigés",
        canonicalTitles = listOf(
          "exercices corriges", "exercices d'analyse", "exercices d'algebre", "bibliotheque d'exercices",
          "exo7 exercices", "bibmath exercices",
        ),
        subjectSynonyms = listOf(
          "exercices", "corrige", "enonce", "analyse", "algebre", "suites", "fonctions", "matrices",
        ),
      ),
      CourseKnowledgeProfile(
        id = "course_diff_eq",
        triggerPhrases = setOf(
          "differential equations", "ordinary differential equations", "diffy qs",
          "equations differentielles", "equa diff",
        ),
        intent = QueryIntent.MATHEMATICAL_SUBJECT,
        domain = SearchDomain.MATHEMATICS,
        detectedLanguageCode = null,
        providerDispatchQuery = "Differential Equations",
        canonicalTitles = listOf(
          "differential equations", "notes on diffy qs", "ordinary differential equations",
          "equations differentielles", "laplace transforms",
        ),
        subjectSynonyms = listOf(
          "differential equations", "ode", "equations differentielles", "fourier", "laplace", "linear systems",
        ),
      ),
      CourseKnowledgeProfile(
        id = "course_discrete_math",
        triggerPhrases = setOf(
          "discrete math", "discrete mathematics", "mathematiques discretes",
          "graph theory", "theorie des graphes", "combinatorics", "combinatoire", "denombrement",
        ),
        intent = QueryIntent.MATHEMATICAL_SUBJECT,
        domain = SearchDomain.MATHEMATICS,
        detectedLanguageCode = null,
        providerDispatchQuery = "Discrete Mathematics",
        canonicalTitles = listOf(
          "discrete mathematics", "graph theory", "combinatorics", "mathematiques discretes",
          "denombrement", "theorie des graphes",
        ),
        subjectSynonyms = listOf(
          "discrete mathematics", "combinatorics", "graph theory", "counting", "sequences", "logic",
        ),
      ),
      CourseKnowledgeProfile(
        id = "course_math_logic",
        triggerPhrases = setOf(
          "mathematical logic", "logique mathematique", "set theory", "theorie des ensembles", "modal logic",
        ),
        intent = QueryIntent.MATHEMATICAL_SUBJECT,
        domain = SearchDomain.MATHEMATICS,
        detectedLanguageCode = null,
        providerDispatchQuery = "Mathematical Logic",
        canonicalTitles = listOf(
          "open logic text", "set theory", "mathematical logic", "logique mathematique", "incompleteness",
        ),
        subjectSynonyms = listOf(
          "logic", "set theory", "completeness", "godel", "computability", "logique", "ensembles",
        ),
      ),
      CourseKnowledgeProfile(
        id = "course_asd1",
        triggerPhrases = setOf(
          "asd1", "asd 1", "algo 1", "algorithmique 1", "algorithmique et structures de donnees",
          "algorithmique et structures de donnees 1", "algorithms and data structures",
          "الخوارزميات وهياكل البيانات", "خوارزميات وهياكل البيانات", "خوارزميات 1", "هياكل البيانات 1",
        ),
        intent = QueryIntent.UNIVERSITY_COURSE,
        domain = SearchDomain.COMPUTER_SCIENCE,
        detectedLanguageCode = null,
        providerDispatchQuery = "Algorithm",
        canonicalTitles = listOf(
          "asd1", "asd 1", "algorithmique et structures de donnees", "algorithms and data structures",
          "data structures and algorithms", "introduction to algorithms", "algorithmique",
          "algorithmes", "algorithme", "algorithmes et programmation", "structures de donnees et algorithmes",
          "structures de donnees", "algorithms", "data structures", "algo 1",
          "الخوارزميات وهياكل البيانات", "هياكل البيانات والخوارزميات", "خوارزميات 1",
        ),
        subjectSynonyms = listOf(
          "algorithmique", "algorithmes", "algorithme", "algorithms", "algorithm",
          "data structures", "structures de donnees",
          "sorting", "recursion", "linked lists", "trees", "graphs", "complexity",
          "خوارزميات", "هياكل البيانات", "تعقيد الخوارزميات",
        ),
      ),
      CourseKnowledgeProfile(
        id = "course_arabic_prog_1",
        triggerPhrases = setOf("برمجه 1", "برمجة 1", "مقدمه في البرمجه", "اساسيات البرمجه", "programming 1", "introductory programming"),
        intent = QueryIntent.UNIVERSITY_COURSE,
        domain = SearchDomain.COMPUTER_SCIENCE,
        detectedLanguageCode = "ar",
        providerDispatchQuery = "برمجة",
        canonicalTitles = listOf(
          "برمجه 1", "مقدمه في البرمجه", "اساسيات البرمجه", "مدخل الي البرمجه", "تعلم البرمجه",
          "البرمجه للمبتدئين", "مبادئ البرمجه", "الخوارزميات والبرمجه", "البرمجه بلغه بايثون",
          "لغه البرمجه", "اساسيات بايثون", "تعلم بايثون",
          "introduction to programming", "introductory programming", "programming fundamentals",
          "python programming", "learn programming", "programmation 1", "how to design programs",
          "think python", "structure and interpretation of computer programs",
        ),
        subjectSynonyms = listOf(
          "برمجه", "البرمجه", "بايثون", "لغه سي", "تطوير البرمجيات",
          "programming", "programmation", "coding", "python", "programming fundamentals",
        ),
      ),
      CourseKnowledgeProfile(
        id = "course_physics_1",
        triggerPhrases = setOf(
          "physics 1", "physique 1", "mecanique du point", "فيزياء 1", "الفيزياء 1", "فيزياء عامه 1",
        ),
        intent = QueryIntent.UNIVERSITY_COURSE,
        domain = SearchDomain.PHYSICS_ENGINEERING,
        detectedLanguageCode = null,
        providerDispatchQuery = "Physics",
        canonicalTitles = listOf(
          "physics 1", "university physics volume 1", "general physics 1",
          "physique 1", "physique generale", "mecanique du point", "الفيزياء 1", "ميكانيكا كلاسيكية",
        ),
        subjectSynonyms = listOf(
          "physics", "physique", "mechanics", "mecanique", "kinematics", "dynamics", "فيزياء", "ميكانيكا",
        ),
      ),
      CourseKnowledgeProfile(
        id = "course_prob_stats",
        triggerPhrases = setOf(
          "probability and statistics", "probability statistics",
          "probabilites et statistiques", "probabilite et statistique", "probabilite statistique",
          "probabilites 1", "الاحتمالات والاحصاء", "احتمالات 1",
        ),
        intent = QueryIntent.MATHEMATICAL_SUBJECT,
        domain = SearchDomain.MATHEMATICS,
        detectedLanguageCode = null,
        providerDispatchQuery = "Probability Statistics",
        canonicalTitles = listOf(
          "probability and statistics", "introduction to probability", "probabilites et statistiques",
          "cours de probabilites", "الاحتمالات والاحصاء", "مبادئ الاحتمالات",
        ),
        subjectSynonyms = listOf(
          "probability", "statistics", "probabilites", "statistiques", "random variables", "احتمالات", "احصاء",
        ),
      ),
      CourseKnowledgeProfile(
        id = "course_databases",
        triggerPhrases = setOf("databases", "database systems", "bases de donnees", "قواعد البيانات"),
        intent = QueryIntent.PROGRAMMING_TOPIC,
        domain = SearchDomain.COMPUTER_SCIENCE,
        detectedLanguageCode = null,
        providerDispatchQuery = "Database Systems",
        canonicalTitles = listOf(
          "database systems", "fundamentals of database systems", "bases de donnees", "قواعد البيانات",
        ),
        subjectSynonyms = listOf(
          "databases", "sql", "relational algebra", "bases de donnees", "قواعد البيانات",
        ),
      ),
      CourseKnowledgeProfile(
        id = "book_muqaddimah_ibn_khaldun",
        triggerPhrases = setOf("مقدمه ابن خلدون", "المقدمه ابن خلدون", "مقدمة ابن خلدون", "muqaddimah", "al muqaddimah", "the muqaddimah", "ibn khaldun muqaddimah"),
        intent = QueryIntent.SPECIFIC_BOOK,
        domain = SearchDomain.ARABIC_CLASSICAL_LITERATURE,
        detectedLanguageCode = "ar",
        providerDispatchQuery = "مقدمة ابن خلدون",
        canonicalTitles = listOf(
          "مقدمه ابن خلدون", "المقدمه", "كتاب العبر", "تاريخ ابن خلدون",
          "al muqaddimah", "the muqaddimah", "muqaddimah", "prolegomena",
        ),
        expectedAuthorTokens = listOf("ابن خلدون", "خلدون", "عبد الرحمن بن خلدون", "ibn khaldun", "khaldun"),
        subjectSynonyms = listOf(
          "التاريخ", "علم الاجتماع", "العمران", "تراث", "فلسفة التاريخ",
          "islamic history", "historiography", "sociology", "arabic classics",
        ),
      ),
    )

  private val domainConflictKeywords: Map<SearchDomain, Set<String>> =
    mapOf(
      SearchDomain.MATHEMATICS to setOf(
        "anatomy", "physiology", "nursing", "clinical", "medical", "pharmacology",
        "biology", "genetics", "microbiology", "poetry", "romance", "cookbook",
        "gardening", "fiction novel", "shakespeare", "surah", "tafsir",
        "تشريح", "تمريض", "شعر", "روايه",
      ),
      SearchDomain.COMPUTER_SCIENCE to setOf(
        "anatomy", "physiology", "nursing", "clinical", "pharmacology", "botany",
        "gardening", "poetry", "roman", "cookbook", "shakespeare", "ancient rome",
        "تشريح", "تمريض", "روايه", "شعر", "تفسير",
        "برمجه العقل", "العقل", "التنميه البشريه", "اعلان", "تسويق",
      ),
      SearchDomain.ARABIC_CLASSICAL_LITERATURE to setOf(
        "nursing", "clinical", "organic chemistry", "javascript", "react", "kubernetes",
      ),
    )

  fun analyze(query: SearchQuery): QueryUnderstanding {
    val raw = query.query.trim()
    val cacheKey =
      QueryCacheKey(
        raw = raw,
        field = query.field,
        language = query.language,
        categoryFilter = query.categoryFilter,
        authorFilter = query.authorFilter,
        bypassCorrection = query.bypassCorrection,
      )
    analysisCache[cacheKey]?.let { return it }

    val normOriginal = SearchTextNormalizer.normalize(raw)
    if (normOriginal.isEmpty()) {
      return QueryUnderstanding(
        originalQuery = raw,
        normalizedOriginal = "",
        correctedQuery = raw,
        normalizedCorrected = "",
        suggestedCorrection = null,
        correctionConfidence = 0f,
        shouldAutoApplyCorrection = false,
        effectiveQuery = raw,
        normalizedEffective = "",
        providerDispatchQuery = raw,
        intent = QueryIntent.GENERAL_EDUCATIONAL,
        domain = SearchDomain.GENERAL,
        detectedLanguageCode = query.language.code.takeIf { it.isNotBlank() },
        distinctiveTerms = emptyList(),
        levelTokens = emptyList(),
        canonicalTitles = emptyList(),
        expectedAuthorTokens = emptyList(),
        subjectSynonyms = emptyList(),
        conflictingDomainKeywords = emptySet(),
      ).also { analysisCache[cacheKey] = it }
    }

    // 1. Spell check token by token (respecting protected vocabulary, short words, and numbers)
    val spellResult = runSpellingCorrection(raw, normOriginal, query.language)
    val effectiveBase =
      if (!query.bypassCorrection && spellResult.shouldAutoApply && spellResult.correctedQuery != null) {
        spellResult.correctedQuery
      } else {
        raw
      }
    val normCorrected =
      if (spellResult.correctedQuery == null) normOriginal
      else SearchTextNormalizer.normalize(spellResult.correctedQuery)
    val normEffective =
      if (effectiveBase === raw) normOriginal else normCorrected

    // 2. Match against course / specific book / academic subject knowledge base
    val candidateForms =
      buildSet {
        add(normOriginal)
        add(normEffective)
        add(normCorrected)
        val spaced = SearchTextNormalizer.joinSplitWords(normEffective)
        if (spaced.isNotEmpty()) add(spaced)
      }

    val matchedProfile =
      courseKnowledgeBase.firstOrNull { profile ->
        candidateForms.any { form ->
          profile.triggerPhrases.any { trigger ->
            form == trigger ||
              SearchTextNormalizer.containsWordOrPhrase(form, trigger)
          }
        }
      }

    // 3. Classify intent & domain
    val effectiveWords = SearchTextNormalizer.extractWordsFromNormalized(normEffective)
    val levelTokens = SearchTextNormalizer.extractLevelTokensFromNormalized(normEffective)
    val distinctiveTerms =
      effectiveWords.filter { tok ->
        !tok.all { it.isDigit() } &&
          tok !in SearchTextNormalizer.STOPWORDS &&
          tok !in SearchTextNormalizer.GENERIC_ACADEMIC_WORDS &&
          tok.length >= 2
      }

    val domain =
      matchedProfile?.domain
        ?: inferDomain(normEffective, effectiveWords)

    val intent =
      when {
        query.field == SearchField.AUTHOR || query.authorFilter.isNotBlank() -> QueryIntent.AUTHOR
        query.field == SearchField.ISBN || raw.filter { it.isDigit() || it == 'X' || it == 'x' }.length >= 10 ->
          QueryIntent.SPECIFIC_BOOK
        matchedProfile != null -> matchedProfile.intent
        levelTokens.isNotEmpty() && domain in setOf(SearchDomain.MATHEMATICS, SearchDomain.COMPUTER_SCIENCE, SearchDomain.PHYSICS_ENGINEERING) ->
          QueryIntent.UNIVERSITY_COURSE
        domain == SearchDomain.MATHEMATICS -> QueryIntent.MATHEMATICAL_SUBJECT
        domain == SearchDomain.COMPUTER_SCIENCE -> QueryIntent.PROGRAMMING_TOPIC
        raw.startsWith("\"") && raw.endsWith("\"") -> QueryIntent.SPECIFIC_BOOK
        distinctiveTerms.size >= 3 && domain in setOf(SearchDomain.ARABIC_CLASSICAL_LITERATURE, SearchDomain.LITERATURE, SearchDomain.HISTORY_HUMANITIES) ->
          QueryIntent.SPECIFIC_BOOK
        else -> QueryIntent.GENERAL_EDUCATIONAL
      }

    val detectedLang =
      when {
        query.language != LanguageFilter.ALL -> query.language.code
        BookItem.containsArabicScript(raw) -> "ar"
        matchedProfile?.detectedLanguageCode != null -> matchedProfile.detectedLanguageCode
        isFrenchText(raw, normEffective) -> "fr"
        else -> null
      }

    // 4. Build provider dispatch query:
    // If bypassCorrection = true -> send original raw unchanged.
    // Otherwise use canonical course dispatch query for cryptic acronyms/code-like queries (e.g. ASD1),
    // or corrected spelling for misspelled queries (e.g. "algeber 1" -> "Algebra 1").
    val providerDispatch =
      when {
        query.bypassCorrection -> raw
        matchedProfile != null && (
          matchedProfile.id == "course_asd1" ||
            matchedProfile.id == "course_arabic_prog_1" ||
            (spellResult.shouldAutoApply && spellResult.correctedQuery != null)
          ) -> matchedProfile.providerDispatchQuery
        spellResult.shouldAutoApply && spellResult.correctedQuery != null -> spellResult.correctedQuery
        else -> raw
      }

    val conflicts =
      if (domain in domainConflictKeywords) {
        val baseConflicts = domainConflictKeywords[domain].orEmpty()
        // Never treat a keyword as conflicting if the user explicitly searched for it
        baseConflicts.filterNot { kw -> kw in effectiveWords }.toSet()
      } else {
        emptySet()
      }

    val generalSynonyms =
      if (matchedProfile != null) {
        emptyList()
      } else {
        buildGeneralSynonyms(effectiveWords, domain)
      }

    return QueryUnderstanding(
      originalQuery = raw,
      normalizedOriginal = normOriginal,
      correctedQuery = spellResult.correctedQuery ?: raw,
      normalizedCorrected = normCorrected,
      suggestedCorrection = spellResult.correctedQuery?.takeIf { !it.equals(raw, ignoreCase = true) },
      correctionConfidence = spellResult.confidence,
      shouldAutoApplyCorrection = !query.bypassCorrection && spellResult.shouldAutoApply && spellResult.correctedQuery != null,
      effectiveQuery = effectiveBase,
      normalizedEffective = normEffective,
      providerDispatchQuery = providerDispatch,
      intent = intent,
      domain = domain,
      detectedLanguageCode = detectedLang,
      distinctiveTerms = distinctiveTerms,
      levelTokens = levelTokens,
      canonicalTitles = matchedProfile?.canonicalTitles.orEmpty(),
      expectedAuthorTokens = matchedProfile?.expectedAuthorTokens.orEmpty(),
      subjectSynonyms = matchedProfile?.subjectSynonyms ?: generalSynonyms,
      conflictingDomainKeywords = conflicts,
    ).also { analysisCache[cacheKey] = it }
  }

  private fun buildGeneralSynonyms(
    words: List<String>,
    domain: SearchDomain,
  ): List<String> {
    val out = LinkedHashSet<String>()
    val wordSet = words.toSet()
    if ("mathematics" in wordSet || "math" in wordSet || "maths" in wordSet || "mathematiques" in wordSet) {
      out += listOf("math", "mathematics", "mathematiques", "رياضيات")
    }
    if ("algebra" in wordSet || "algebre" in wordSet || "جبر" in wordSet || "الجبر" in wordSet) {
      out += listOf("algebra", "algebre", "جبر", "الجبر")
    }
    if ("calculus" in wordSet || "analyse" in wordSet || "analysis" in wordSet) {
      out += listOf("calculus", "analyse", "mathematical analysis")
    }
    if ("programming" in wordSet || "programmation" in wordSet || "coding" in wordSet || "برمجه" in wordSet) {
      out += listOf("programming", "programmation", "computer science", "برمجه")
    }
    if ("algorithms" in wordSet || "algorithm" in wordSet || "algorithmique" in wordSet || "خوارزميات" in wordSet) {
      out += listOf("algorithms", "algorithmique", "data structures", "خوارزميات")
    }
    if ("probability" in wordSet || "probabilite" in wordSet || "probabilites" in wordSet ||
      "statistics" in wordSet || "statistique" in wordSet || "statistiques" in wordSet
    ) {
      out += listOf("probability", "statistics", "probabilites", "statistiques", "احتمالات", "احصاء")
    }
    if (domain == SearchDomain.BIOMED_HEALTH && ("medicine" in wordSet || "medical" in wordSet)) {
      out += listOf("medicine", "medical", "clinical", "health")
    }
    return out.toList()
  }

  private data class SpellCheckOutcome(
    val correctedQuery: String?,
    val confidence: Float,
    val shouldAutoApply: Boolean,
  )

  private fun runSpellingCorrection(
    raw: String,
    normRaw: String,
    langFilter: LanguageFilter,
  ): SpellCheckOutcome {
    val tokens = raw.trim().split(WHITESPACE_REGEX).filter { it.isNotBlank() }
    if (tokens.isEmpty()) return SpellCheckOutcome(null, 0f, false)

    var changed = false
    var minConfidence = 1.0f
    val outTokens = ArrayList<String>(tokens.size)
    val preferFrench = langFilter == LanguageFilter.FRENCH || isFrenchText(raw, normRaw)

    for (tok in tokens) {
      val normTok = SearchTextNormalizer.normalize(tok)
      // Preserve numbers, single-char tokens, and known course/protected words
      if (normTok.length <= 2 ||
        normTok.all { it.isDigit() } ||
        normTok in protectedVocabulary ||
        normTok in SearchTextNormalizer.STOPWORDS
      ) {
        outTokens += tok
        continue
      }

      // 1. Check explicit typo override table
      val explicit = exactTypoMap[normTok]
      if (explicit != null) {
        val (replacement, conf) = explicit
        // Avoid replacing valid ASCII French spellings like "algebre" or "mathematiques" unless clearly misspelled
        if (SearchTextNormalizer.normalize(replacement) == normTok && tok.equals(replacement, ignoreCase = true)) {
          outTokens += tok
        } else if (normTok == "algebre" || normTok == "mathematiques" || normTok == "geometrie") {
          // Valid unaccented French input -> don't force an auto-rewrite; keep clean
          outTokens += tok
        } else {
          outTokens += replacement
          changed = true
          minConfidence = minOf(minConfidence, conf)
        }
        continue
      }

      // 2. Fuzzy Damerau-Levenshtein lookup only for tokens >= 5 chars (prevents wrong alterations on short/ambiguous words)
      if (normTok.length >= 5) {
        val match = findBestDictionaryMatch(normTok, preferFrench)
        if (match != null) {
          outTokens += match.first
          changed = true
          minConfidence = minOf(minConfidence, match.second)
          continue
        }
      }

      outTokens += tok
    }

    if (!changed) return SpellCheckOutcome(null, 0f, false)
    val candidate = outTokens.joinToString(" ")
    if (SearchTextNormalizer.normalize(candidate) == normRaw && candidate.equals(raw, ignoreCase = true)) {
      return SpellCheckOutcome(null, 0f, false)
    }
    val autoApply = minConfidence >= 0.80f
    return SpellCheckOutcome(correctedQuery = candidate, confidence = minConfidence, shouldAutoApply = autoApply)
  }

  private fun findBestDictionaryMatch(normTok: String, preferFrench: Boolean): Pair<String, Float>? {
    val isArabicTok = BookItem.containsArabicScript(normTok)
    val maxAllowedDist = if (normTok.length >= 8) 2 else 1

    var bestEntry: DictionaryEntry? = null
    var bestDist = Int.MAX_VALUE
    var secondBestDist = Int.MAX_VALUE

    for (entry in academicVocabulary) {
      val entryIsArabic = BookItem.containsArabicScript(entry.canonicalDisplay)
      if (isArabicTok != entryIsArabic) continue
      if (kotlin.math.abs(entry.normalized.length - normTok.length) > maxAllowedDist) continue
      val dist = SearchTextNormalizer.damerauLevenshtein(normTok, entry.normalized)
      if (dist in 1..maxAllowedDist) {
        if (dist < bestDist) {
          secondBestDist = bestDist
          bestDist = dist
          bestEntry = entry
        } else if (dist == bestDist) {
          // Prefer matching language or French accent variant when tie
          if (preferFrench && entry.isFrench && !(bestEntry?.isFrench ?: false)) {
            bestEntry = entry
          } else if (!preferFrench && !entry.isFrench && (bestEntry?.isFrench == true)) {
            bestEntry = entry
          } else {
            secondBestDist = dist
          }
        } else if (dist < secondBestDist) {
          secondBestDist = dist
        }
      }
    }

    val winner = bestEntry ?: return null
    // Require strong first-letter or length similarity, and reject ambiguous ties with equal edit distance
    val sameFirstChar = normTok.first() == winner.normalized.first()
    val confidence =
      when {
        bestDist == 1 && sameFirstChar -> 0.90f
        bestDist == 1 -> 0.82f
        bestDist == 2 && sameFirstChar && normTok.length >= 8 && secondBestDist > bestDist -> 0.84f
        bestDist == 2 && sameFirstChar -> 0.75f
        else -> 0.65f
      }
    // Never suggest low-confidence guesses
    if (confidence < 0.74f) return null
    return winner.canonicalDisplay to confidence
  }

  private fun inferDomain(normEffective: String, words: List<String>): SearchDomain {
    fun hasAny(vararg keys: String): Boolean =
      keys.any { k ->
        k in words || (k.contains(' ') && SearchTextNormalizer.containsWordOrPhrase(normEffective, k))
      }

    return when {
      hasAny(
        "quran", "hadith", "tafsir", "fiqh", "seerah", "sira",
        "islam", "islamic", "islamic studies", "islamic heritage", "islamique",
        "قران", "القران", "حديث", "تفسير", "فقه", "سيرة", "السيرة",
        "اسلام", "الاسلام", "اسلامي", "إسلام", "إسلامي", "الإسلام",
      ) -> SearchDomain.ISLAMIC_HERITAGE
      hasAny(
        "مقدمة ابن خلدون", "ابن خلدون", "خلدون", "الف ليلة", "طوق الحمامة", "ادب", "الأدب العربي",
        "المتنبي", "الجاحظ", "سيبويه", "شعر",
      ) -> SearchDomain.ARABIC_CLASSICAL_LITERATURE
      hasAny(
        "algebra", "algebre", "calculus", "analyse", "analysis", "geometry", "geometrie",
        "topology", "topologie", "linear algebra", "algebre lineaire", "probability", "probabilites",
        "statistics", "statistiques", "mathematics", "mathematiques", "math", "maths", "trigonometry",
        "trigonometrie", "differential", "diffy", "ode", "pde", "discrete", "combinatorics",
        "combinatoire", "denombrement", "graph theory", "graphes", "logic", "logique", "ensembles",
        "suites", "series", "limites", "continuite", "derivees", "integrales", "matrices", "determinants",
        "convex", "optimization", "optimisation", "galois", "riemann", "fourier", "laplace",
        "exo7", "numdam", "bibmath", "culturemath", "oeis", "dlmf",
        "mpsi", "pcsi", "capes", "agregation", "grand oral", "maths expertes", "automatismes",
        "exercices corriges", "bibliotheque d'exercices", "bibliotheque de problemes", "formulaire",
        "رياضيات", "جبر", "تحليل", "هندسة", "احتمالات", "احصاء",
      ) -> SearchDomain.MATHEMATICS
      hasAny(
        "programming", "programmation", "algorithm", "algorithms", "algorithmique",
        "data structures", "structures de donnees", "asd1", "asd", "python", "java",
        "kotlin", "computer science", "informatique", "software", "operating systems",
        "databases", "machine learning", "deep learning", "clean architecture",
        "برمجة", "برمجه", "خوارزميات", "حاسوب", "هياكل",
      ) -> SearchDomain.COMPUTER_SCIENCE
      hasAny(
        "physics", "physique", "quantum", "quantique", "thermodynamics", "mechanics",
        "aerospace", "relativity", "astronomy", "chemistry", "chimie", "فيزياء", "كيمياء",
      ) -> SearchDomain.PHYSICS_ENGINEERING
      hasAny(
        "biology", "biologie", "medicine", "medical", "anatomy", "clinical", "health",
        "pharmacology", "genetics", "طب", "احياء",
      ) -> SearchDomain.BIOMED_HEALTH
      hasAny(
        "novel", "fiction", "poetry", "poem", "classic", "classics", "miserables",
        "austen", "hugo", "shakespeare", "odyssey", "iliad", "رواية",
      ) -> SearchDomain.LITERATURE
      hasAny(
        "history", "histoire", "philosophy", "philosophie", "economics", "economie",
        "sociology", "law", "droit", "policy", "تاريخ", "فلسفة",
      ) -> SearchDomain.HISTORY_HUMANITIES
      else -> SearchDomain.GENERAL
    }
  }

  private fun isFrenchText(raw: String, norm: String): Boolean {
    if (raw.any { it in "éèêëàâçùûîïôœ" }) return true
    val words = SearchTextNormalizer.splitNormalizedWords(norm).toSet()
    val frenchMarkers =
      setOf(
        "cours", "exercices", "corriges", "problemes", "algebre", "analyse", "calcul", "mathematiques",
        "informatique", "programmation", "algorithmique", "structures", "donnees", "lineaire", "logique",
        "probabilites", "statistiques", "bases", "mecanique", "quantique",
        "physique", "histoire", "philosophie", "litterature", "these", "theses", "francais",
        "bibmath", "culturemath", "exo7", "numdam", "mpsi", "pcsi", "capes", "agregation", "bts",
        "seconde", "expertes", "dictionnaire", "formulaire", "suites", "derivees", "integrales",
        "topologie", "arithmetique", "denombrement", "ensembles", "fonctions",
      )
    return words.any { it in frenchMarkers }
  }
}
