package com.example.core.recommendation

import com.example.core.i18n.AynoxStrings
import com.example.core.model.BookCategory
import com.example.core.model.BookItem
import com.example.core.model.ProviderTier
import com.example.core.model.SourceAccessType
import com.example.core.search.SearchTextNormalizer

/**
 * Exact 15 ordered homepage discovery categories required by AYNOX-Library.
 */
enum class HomeCategoryId(
  val order: Int,
  val queryTerm: String,
  val isTopicFilterable: Boolean,
) {
  CONTINUE_READING(1, "", false),
  RECENTLY_ADDED(2, "classic literature", false),
  FREE_BOOKS(3, "open access books", false),
  MATHEMATICS(4, "Mathematics", true),
  PSYCHOLOGY(5, "Psychology", true),
  CS_PROGRAMMING(6, "Computer Science Programming", true),
  ENGINEERING_TECH(7, "Engineering Technology", true),
  PHYSICS(8, "Physics", true),
  LITERATURE_NOVELS(9, "Literature Novels", true),
  HISTORY(10, "History", true),
  PHILOSOPHY(11, "Philosophy", true),
  LANGUAGES(12, "Language Learning", true),
  ISLAMIC_STUDIES(13, "Islamic Studies", true),
  POPULAR_ACADEMIC(14, "Academic Textbook", false),
  RECOMMENDED_BOOKS(15, "University Course", false),
  ;

  fun localizedTitle(strings: AynoxStrings): String =
    when (this) {
      CONTINUE_READING -> strings.catContinueReading
      RECENTLY_ADDED -> strings.catRecentlyAdded
      FREE_BOOKS -> strings.catFreeBooks
      MATHEMATICS -> strings.catMathematics
      PSYCHOLOGY -> strings.catPsychology
      CS_PROGRAMMING -> strings.catCsProgramming
      ENGINEERING_TECH -> strings.catEngineeringTech
      PHYSICS -> strings.catPhysics
      LITERATURE_NOVELS -> strings.catLiteratureNovels
      HISTORY -> strings.catHistory
      PHILOSOPHY -> strings.catPhilosophy
      LANGUAGES -> strings.catLanguages
      ISLAMIC_STUDIES -> strings.catIslamicStudies
      POPULAR_ACADEMIC -> strings.catPopularAcademic
      RECOMMENDED_BOOKS -> strings.catRecommendedBooks
    }

  fun toBookCategory(strings: AynoxStrings): BookCategory =
    BookCategory(
      id = name.lowercase(),
      queryTerm = queryTerm.ifBlank { localizedTitle(strings) },
      labelEn = queryTerm.ifBlank { localizedTitle(strings) },
      labelAr = localizedTitle(strings),
      labelFr = localizedTitle(strings),
    )

  companion object {
    val ordered: List<HomeCategoryId> = entries.sortedBy { it.order }
  }
}

enum class IslamicSubcategory(
  val id: String,
  val sampleQuery: String,
) {
  ALL("all", "Islamic Studies"),
  QURAN_TAFSIR("quran_tafsir", "Quran Tafsir"),
  HADITH_SUNNAH("hadith_sunnah", "Hadith"),
  FIQH("fiqh", "Fiqh"),
  ISLAMIC_HISTORY("islamic_history", "Islamic History"),
  AQEEDAH("aqeedah", "Aqeedah"),
  ARABIC_CLASSICAL_HERITAGE("classical_heritage", "التراث الإسلامي"),
  ISLAMIC_ACADEMIC("islamic_academic", "Islamic Philosophy"),
  ;

  fun localizedTitle(strings: AynoxStrings): String =
    when (this) {
      ALL -> strings.islamicAllSubcategory
      QURAN_TAFSIR -> strings.islamicSubQuranTafsir
      HADITH_SUNNAH -> strings.islamicSubHadithSunnah
      FIQH -> strings.islamicSubFiqh
      ISLAMIC_HISTORY -> strings.islamicSubHistory
      AQEEDAH -> strings.islamicSubAqeedah
      ARABIC_CLASSICAL_HERITAGE -> strings.islamicSubClassicalHeritage
      ISLAMIC_ACADEMIC -> strings.islamicSubAcademic
    }
}

/**
 * Bilingual (EN / AR / FR) multi-label subject classifier and strict Free Books filter
 * for the 15-section redesigned homepage.
 */
object HomeCategoryClassifier {

  private val mathKeywords =
    listOf(
      "math", "mathematics", "mathematiques", "algebra", "algebre", "analyse", "analysis",
      "calculus", "calcul", "geometry", "geometrie", "topology", "topologie", "probability",
      "probabilite", "statistics", "statistique", "linear algebra", "number theory",
      "differential", "integral", "trigonometry", "combinatorics", "exo7", "numdam",
      "رياضيات", "جبر", "تحليل", "هندسة", "احتمالات", "إحصاء", "تفاضل", "تكامل",
    )

  private val psychologyKeywords =
    listOf(
      "psychology", "psychologie", "psychological", "cognitive", "cognition", "behavioral",
      "behavioural", "neuropsychology", "psychotherapy", "psychoanalysis", "psychanalyse",
      "mental health", "developmental psychology", "social psychology", "psychiatry",
      "psychiatrie", "counseling", "mindset", "emotional intelligence",
      "علم النفس", "نفسي", "سيكولوجيا", "السلوك", "معرفي", "الصحة النفسية", "العلاج النفسي",
    )

  private val csKeywords =
    listOf(
      "computer science", "programming", "programmer", "software", "algorithm", "algorithms",
      "algorithmique", "data structure", "structures de donnees", "asd1", "python", "kotlin",
      "java", "c++", "javascript", "typescript", "rust", "machine learning", "deep learning",
      "artificial intelligence", "intelligence artificielle", "database", "databases", "sql",
      "operating system", "systeme d'exploitation", "compiler", "cryptography", "cybersecurity",
      "informatique", "programmation", "developpement", "genie logiciel", "dblp", "inria",
      "علوم الحاسوب", "برمجة", "خوارزميات", "هياكل البيانات", "ذكاء اصطناعي", "قواعد البيانات",
      "بايثون", "أنظمة التشغيل", "هندسة البرمجيات",
    )

  private val engineeringKeywords =
    listOf(
      "engineering", "ingenierie", "technology", "technologie", "electrical", "electronics",
      "electronique", "mechanical", "mecanique", "civil engineering", "aerospace", "robotics",
      "robotique", "thermodynamics", "thermodynamique", "control systems", "telecommunications",
      "signal processing", "materials science", "manufacturing", "architecture", "circuit",
      "هندسة", "تكنولوجيا", "تقنية", "إلكترونيات", "كهربائية", "ميكانيك", "روبوتات", "اتصالات",
    )

  private val physicsKeywords =
    listOf(
      "physics", "physique", "quantum", "quantique", "relativity", "relativite", "mechanics",
      "electromagnetism", "electromagnetisme", "optics", "optique", "astrophysics",
      "astrophysique", "nuclear", "nucleaire", "particle physics", "cosmology", "cosmologie",
      "condensed matter", "statistical mechanics", "cern", "arxiv physics",
      "فيزياء", "الكم", "النسبية", "ميكانيكا", "كهرومغناطيسية", "بصريات", "فلك", "ذر",
    )

  private val literatureKeywords =
    listOf(
      "literature", "litterature", "novel", "novels", "roman", "romans", "fiction", "poetry",
      "poesie", "drama", "theatre", "classic", "classics", "short stories", "nouvelles",
      "shakespeare", "austen", "dickens", "dostoevsky", "tolstoy", "victor hugo", "balzac",
      "cervantes", "anthology", "prose", "folklore", "tales",
      "أدب", "رواية", "روايات", "قصة", "قصص", "شعر", "ديوان", "مسرح", "نثر", "كلاسيكيات",
    )

  private val historyKeywords =
    listOf(
      "history", "histoire", "historical", "historique", "ancient", "medieval", "modern history",
      "world history", "civilization", "civilisation", "empire", "dynasty", "archaeology",
      "archeologie", "revolution", "renaissance", "chronicle", "ibn khaldun", "herodotus",
      "تاريخ", "حضارة", "عصور", "تراث تاريخي", "سيرة تاريخية", "آثار", "أندلس", "خلافة",
    )

  private val philosophyKeywords =
    listOf(
      "philosophy", "philosophie", "philosophical", "ethics", "ethique", "metaphysics",
      "metaphysique", "epistemology", "epistemologie", "logic", "logique", "stoicism",
      "plato", "platon", "aristotle", "aristote", "kant", "descartes", "spinoza", "nietzsche",
      "averroes", "ibn sina", "al-farabi", "existentialism", "phenomenology",
      "فلسفة", "منطق", "أخلاق", "ميتافيزيقا", "نظرية المعرفة", "فكر", "ابن رشد", "ابن سينا",
    )

  private val languageKeywords =
    listOf(
      "language learning", "linguistics", "linguistique", "grammar", "grammaire", "dictionary",
      "dictionnaire", "vocabulary", "vocabulaire", "phonetics", "phonetique", "syntax",
      "syntaxe", "translation", "traduction", "learn arabic", "learn french", "learn english",
      "esl", "fle", "rhetoric", "eloquence", "philology",
      "لغة", "لغات", "نحو", "صرف", "بلاغة", "معجم", "لسانيات", "قواعد اللغة", "تعلم العربية",
      "تعلم الفرنسية", "تعلم الإنجليزية", "ترجمة",
    )

  private val islamicKeywords =
    listOf(
      "islam", "islamic", "islamique", "quran", "koran", "coran", "tafsir", "hadith", "sunnah",
      "fiqh", "sharia", "usul", "aqidah", "tawhid", "seerah", "sira", "bukhari", "muslim",
      "imam nawawi", "ibn kathir", "ghazali", "al-ghazali", "ibn taymiyyah", "maliki", "hanafi",
      "shafii", "hanbali", "fatwa", "islamic heritage",
      "إسلام", "إسلامي", "قرآن", "تفسير", "حديث", "سنة", "فقه", "عقيدة", "سيرة", "توحيد",
      "أصول الفقه", "شريعة", "صحيح البخاري", "صحيح مسلم", "غزالي", "ابن كثير", "تجويد",
    )

  private val academicKeywords =
    listOf(
      "textbook", "manuel", "course", "cours", "university", "universitaire", "monograph",
      "lecture notes", "thesis", "these", "dissertation", "handbook", "principles of",
      "introduction to", "openstax", "mit", "harvard", "hal", "arxiv", "persee", "erudit",
      "مقرر", "كتاب جامعي", "محاضرات", "أطروحة", "رسالة", "أكاديمي", "بحث علمي",
    )

  private data class CompiledKeyword(
    val rawLower: String,
    val normalized: String,
    val wordBoundaryRegex: Regex?,
  )

  data class BookClassification(
    val matchedTopics: Set<HomeCategoryId>,
    val isAcademicPopular: Boolean,
  )

  private val academicProviderIds: Set<String> =
    setOf(
      "arxiv", "hal", "openstax", "doab", "oapen", "core", "openalex", "semantic_scholar",
      "crossref", "exo7", "numdam", "theses_fr", "persee", "erudit", "openedition",
      "mit_ocw", "harvard_dash", "cern_cds", "nasa_ntrs",
    )

  private val academicTopicIds: Set<HomeCategoryId> =
    setOf(
      HomeCategoryId.MATHEMATICS,
      HomeCategoryId.CS_PROGRAMMING,
      HomeCategoryId.ENGINEERING_TECH,
      HomeCategoryId.PHYSICS,
      HomeCategoryId.PSYCHOLOGY,
    )

  private fun compileKeywords(words: List<String>): List<CompiledKeyword> =
    words.mapNotNull { kw ->
      val norm = SearchTextNormalizer.normalize(kw)
      if (norm.isBlank()) {
        null
      } else {
        val regex =
          if (norm.length <= 4 && norm.all { it in 'a'..'z' || it in '0'..'9' }) {
            Regex("""\b${Regex.escape(norm)}\b""")
          } else {
            null
          }
        CompiledKeyword(
          rawLower = kw.lowercase(),
          normalized = norm,
          wordBoundaryRegex = regex,
        )
      }
    }

  private val precompiledTopics: List<Pair<HomeCategoryId, List<CompiledKeyword>>> =
    listOf(
      HomeCategoryId.MATHEMATICS to compileKeywords(mathKeywords),
      HomeCategoryId.PSYCHOLOGY to compileKeywords(psychologyKeywords),
      HomeCategoryId.CS_PROGRAMMING to compileKeywords(csKeywords),
      HomeCategoryId.ENGINEERING_TECH to compileKeywords(engineeringKeywords),
      HomeCategoryId.PHYSICS to compileKeywords(physicsKeywords),
      HomeCategoryId.LITERATURE_NOVELS to compileKeywords(literatureKeywords),
      HomeCategoryId.HISTORY to compileKeywords(historyKeywords),
      HomeCategoryId.PHILOSOPHY to compileKeywords(philosophyKeywords),
      HomeCategoryId.LANGUAGES to compileKeywords(languageKeywords),
      HomeCategoryId.ISLAMIC_STUDIES to compileKeywords(islamicKeywords),
    )

  private val precompiledAcademicTerms: List<String> =
    academicKeywords.mapNotNull { SearchTextNormalizer.normalize(it).takeIf { norm -> norm.isNotBlank() } }

  /**
   * Strict check for the "Free Books" shelf: ONLY public domain, open-access, or genuinely free
   * non-DRM books from non-restricted providers.
   */
  fun isStrictlyFreeBook(
    book: BookItem,
    providerAccessMap: Map<String, SourceAccessType> = emptyMap(),
  ): Boolean {
    if (!book.isFree || book.isDrmProtected) return false
    if (book.tier == ProviderTier.PREMIUM && !book.formattedPrice.isNullOrBlank()) return false
    val accessType = providerAccessMap[book.providerId]
    if (accessType == SourceAccessType.RESTRICTED) return false
    if (book.accessLabel.contains("restricted", ignoreCase = true) ||
      book.accessLabel.contains("paid", ignoreCase = true)
    ) {
      return false
    }
    return true
  }

  /**
   * Single-pass book classification computing both topic categories (4..13) and academic
   * popularity using pre-normalized keywords and pre-compiled boundary regexes.
   */
  fun classifyBook(book: BookItem): BookClassification {
    val combinedForTopicsAndAcad = buildTopicCombinedText(book)
    val normHaystack = SearchTextNormalizer.normalize(combinedForTopicsAndAcad)
    val rawLower = buildRawLowerText(book)

    val matched = linkedSetOf<HomeCategoryId>()
    for ((cat, compiledList) in precompiledTopics) {
      var hit = false
      for (kw in compiledList) {
        val matchedKw =
          if (kw.wordBoundaryRegex != null) {
            kw.wordBoundaryRegex.containsMatchIn(normHaystack)
          } else {
            normHaystack.contains(kw.normalized) || rawLower.contains(kw.rawLower)
          }
        if (matchedKw) {
          hit = true
          break
        }
      }
      if (hit) matched += cat
    }

    when (book.providerId) {
      "exo7", "numdam", "exo7_cours", "exo7_exercices", "exo7_logique", "numdam_oai", "hal_math" -> matched += HomeCategoryId.MATHEMATICS
      "dblp", "inria", "hal_inria", "free_prog_books_en", "free_prog_books_ar", "free_prog_books_fr" -> matched += HomeCategoryId.CS_PROGRAMMING
      "cern_cds", "nasa_ntrs", "cern_cds_oai", "hal_physics" -> matched += HomeCategoryId.PHYSICS
      "alquran_cloud",
      "hadith_api",
      "islamhouse_api",
      "tanzil_quran",
      "openiti_corpus",
      "quranenc_api",
      "hadeethenc_api",
      "turath_classical",
      "quran_com_v4",
      -> matched += HomeCategoryId.ISLAMIC_STUDIES
    }

    val isAcademic =
      book.providerId in academicProviderIds ||
        precompiledAcademicTerms.any { normHaystack.contains(it) } ||
        ((book.downloadCount ?: 0) > 0 && matched.any { it in academicTopicIds })

    return BookClassification(
      matchedTopics = matched,
      isAcademicPopular = isAcademic,
    )
  }

  private val islamicSubcategoryKeywords: Map<IslamicSubcategory, List<String>> =
    mapOf(
      IslamicSubcategory.QURAN_TAFSIR to
        listOf(
          "quran", "koran", "coran", "surah", "sura", "tafsir", "exegesis", "tajweed", "tajwid",
          "ibn kathir", "tabari", "qurtubi", "jalalayn", "mushaf", "تفسير", "القرآن", "قرآن",
          "سورة", "تجويد", "مصحف", "ابن كثير", "الطبري", "القرطبي",
        ),
      IslamicSubcategory.HADITH_SUNNAH to
        listOf(
          "hadith", "hadeeth", "sunnah", "sunna", "bukhari", "muslim", "tirmidhi", "nawawi",
          "abu dawud", "muwatta", "sahih", "musnad", "حديث", "سنة", "البخاري", "مسلم",
          "الترمذي", "النووي", "صحيح", "مسند", "رياض الصالحين",
        ),
      IslamicSubcategory.FIQH to
        listOf(
          "fiqh", "jurisprudence", "sharia", "shariah", "usul al-fiqh", "maliki", "hanafi",
          "shafii", "hanbali", "fatwa", "madhhab", "فقه", "أصول الفقه", "شريعة", "فتوى",
          "المالكي", "الحنفي", "الشافعي", "الحنبلي", "عبادات", "معاملات",
        ),
      IslamicSubcategory.ISLAMIC_HISTORY to
        listOf(
          "islamic history", "seerah", "sira", "sirah", "caliphate", "andalus", "prophetic biography",
          "ibn khaldun", "ibn hisham", "histoire islamique", "السيرة", "سيرة", "تاريخ إسلامي",
          "التاريخ الإسلامي", "خلافة", "أندلس", "الرحيق المختوم", "البداية والنهاية", "ابن خلدون",
        ),
      IslamicSubcategory.AQEEDAH to
        listOf(
          "aqeedah", "aqidah", "aqida", "tawhid", "tawheed", "creed", "theology", "kalam",
          "wasitiyyah", "tahawiyyah", "عقيدة", "العقيدة", "توحيد", "التوحيد", "أصول الدين",
          "علم الكلام", "الطحاوية", "الواسطية",
        ),
      IslamicSubcategory.ARABIC_CLASSICAL_HERITAGE to
        listOf(
          "classical heritage", "turath", "shamela", "manuscript", "patrimoine", "openiti",
          "kitab", "adab", "balagha", "nahw", "تراث", "التراث", "مخطوط", "شاملة", "بلاغة",
          "نحو", "لسان العرب", "مقدمة", "إحياء علوم الدين", "غزالي",
        ),
      IslamicSubcategory.ISLAMIC_ACADEMIC to
        listOf(
          "islamic studies", "islamic philosophy", "thesis", "dissertation", "monograph",
          "journal", "academic", "universitaire", "philosophy", "orientalism", "études islamiques",
          "دراسات إسلامية", "أكاديمي", "بحث", "رسالة", "أطروحة", "فلسفة إسلامية",
        ),
    )

  /**
   * Classifies a book inside the Islamic Studies domain into 1 or more IslamicSubcategory buckets
   * using both bilingual keywords (EN / AR / FR) and specialized provider IDs.
   */
  fun classifyIslamicSubcategories(book: BookItem): Set<IslamicSubcategory> {
    val normHaystack = SearchTextNormalizer.normalize(buildTopicCombinedText(book))
    val rawLower = buildRawLowerText(book)
    val matched = linkedSetOf<IslamicSubcategory>()

    when (book.providerId) {
      "alquran_cloud", "tanzil_quran", "quranenc_api", "quran_com_v4" ->
        matched += IslamicSubcategory.QURAN_TAFSIR
      "hadith_api", "hadeethenc_api" ->
        matched += IslamicSubcategory.HADITH_SUNNAH
      "turath_classical", "openiti_corpus" ->
        matched += IslamicSubcategory.ARABIC_CLASSICAL_HERITAGE
    }

    for ((sub, keywords) in islamicSubcategoryKeywords) {
      val hit =
        keywords.any { kw ->
          val normKw = SearchTextNormalizer.normalize(kw)
          rawLower.contains(kw.lowercase()) || (normKw.isNotBlank() && normHaystack.contains(normKw))
        }
      if (hit) matched += sub
    }

    return matched
  }

  fun isAcademicPopularBook(book: BookItem): Boolean = classifyBook(book).isAcademicPopular

  /**
   * Returns matching topic categories (4..13) for a book; a book may belong to multiple categories.
   */
  fun classifyTopics(book: BookItem): Set<HomeCategoryId> = classifyBook(book).matchedTopics

  fun matchesCategory(
    book: BookItem,
    categoryId: HomeCategoryId,
    providerAccessMap: Map<String, SourceAccessType> = emptyMap(),
  ): Boolean =
    when (categoryId) {
      HomeCategoryId.CONTINUE_READING -> false // Handled via DownloadedBookEntity progress
      HomeCategoryId.RECENTLY_ADDED -> true
      HomeCategoryId.FREE_BOOKS -> isStrictlyFreeBook(book, providerAccessMap)
      HomeCategoryId.POPULAR_ACADEMIC -> classifyBook(book).isAcademicPopular
      HomeCategoryId.RECOMMENDED_BOOKS -> true
      else -> categoryId in classifyBook(book).matchedTopics
    }

  private fun buildTopicCombinedText(book: BookItem): String =
    buildString(128) {
      append(book.title)
      book.subtitle?.let {
        append(' ')
        append(it)
      }
      if (book.subjects.isNotEmpty()) {
        book.subjects.forEach {
          append(' ')
          append(it)
        }
      }
      book.description?.let {
        append(' ')
        append(if (it.length > 360) it.substring(0, 360) else it)
      }
      if (book.authors.isNotEmpty()) {
        book.authors.forEach {
          append(' ')
          append(it)
        }
      }
    }

  private fun buildRawLowerText(book: BookItem): String =
    buildString(96) {
      append(book.title)
      book.subtitle?.let {
        append(' ')
        append(it)
      }
      if (book.subjects.isNotEmpty()) {
        book.subjects.forEach {
          append(' ')
          append(it)
        }
      }
      book.description?.let {
        append(' ')
        append(if (it.length > 360) it.substring(0, 360) else it)
      }
    }.lowercase()
}
