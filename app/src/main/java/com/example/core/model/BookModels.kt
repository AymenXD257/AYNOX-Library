package com.example.core.model

import androidx.compose.runtime.Immutable
import com.squareup.moshi.JsonClass

enum class BookFormat(val label: String, val extension: String) {
  EPUB("EPUB", "epub"),
  PDF("PDF", "pdf"),
  HTML("HTML", "html"),
  TXT("TXT", "txt"),
  PREVIEW_ONLY("Preview", ""),
  UNKNOWN("Unknown", ""),
}

enum class ProviderTier(val label: String) {
  FREE("Free"),
  PREMIUM("Premium"),
}

enum class SearchField(val label: String) {
  ALL("All Fields"),
  TITLE("Title"),
  AUTHOR("Author"),
  ISBN("ISBN"),
  PUBLISHER("Publisher"),
  SUBJECT("Subject"),
}

enum class LanguageFilter(
  val code: String,
  val label: String,
  val iso6392: String,
) {
  ALL("", "All Languages", ""),
  ARABIC("ar", "العربية", "ara"),
  ENGLISH("en", "English", "eng"),
  FRENCH("fr", "Français", "fre"),
  SPANISH("es", "Español", "spa"),
  GERMAN("de", "Deutsch", "ger"),
}

enum class FormatFilter(val label: String, val format: BookFormat?) {
  ALL("All Formats", null),
  EPUB("EPUB", BookFormat.EPUB),
  PDF("PDF", BookFormat.PDF),
  HTML("HTML", BookFormat.HTML),
  TXT("TXT", BookFormat.TXT),
}

enum class AvailabilityFilter(val label: String) {
  ALL("All Availability"),
  DOWNLOADABLE_ONLY("Downloadable"),
  ONLINE_ONLY("Available Online"),
  AVAILABLE_OFFLINE("Available Offline"),
  PROVIDER_RESTRICTED("Provider-Restricted"),
}

enum class YearFilter(val label: String) {
  ALL("Any Year"),
  RECENT_5_YEARS("Last 5 Years"),
  MODERN_2000_PLUS("2000 & Newer"),
  CLASSIC_PRE_2000("Pre-2000 Classics"),
}

enum class SortOption(val label: String) {
  RELEVANCE("Most Relevant"),
  MOST_LIKED("Most Liked"),
  MOST_VIEWED("Most Viewed"),
  MOST_DOWNLOADED("Most Downloaded"),
  HIGHEST_RATED("Highest Rated"),
  MOST_CITED("Most Cited"),
  DATE_DESC("Newest First"),
  POPULARITY("Most Popular"),
  TITLE_ASC("Title A–Z"),
  AUTHOR_ASC("Author A–Z"),
  DATE_ASC("Oldest"),
  ;

  companion object {
    val searchPrimarySorts: List<SortOption> =
      listOf(
        RELEVANCE,
        MOST_LIKED,
        MOST_VIEWED,
        MOST_DOWNLOADED,
        HIGHEST_RATED,
        DATE_DESC,
      )
  }
}

enum class PriceFilter(val label: String) {
  ALL("All"),
  FREE_ONLY("Free Only"),
  PAID_ONLY("Paid / Premium"),
}

enum class ProviderStatusState {
  ONLINE,
  CACHED,
  RATE_LIMITED,
  AUTH_REQUIRED,
  OFFLINE,
  ERROR,
  UNAVAILABLE,
}

enum class BookAvailabilityState(val label: String) {
  AVAILABLE_OFFLINE("Available Offline"),
  DOWNLOADABLE("Downloadable"),
  AVAILABLE_ONLINE("Available Online"),
  PROVIDER_RESTRICTED("Provider-Restricted"),
}

@Immutable
@JsonClass(generateAdapter = true)
data class BookDownloadOption(
  val format: BookFormat,
  val url: String,
  val mimeType: String,
  val label: String,
  val fileSizeBytes: Long? = null,
)

@Immutable
@JsonClass(generateAdapter = true)
data class BookItem(
  val id: String,
  val providerId: String,
  val providerName: String,
  val tier: ProviderTier,
  val title: String,
  val authors: List<String>,
  val subtitle: String? = null,
  val publisher: String? = null,
  val isbn10: String? = null,
  val isbn13: String? = null,
  val description: String? = null,
  val subjects: List<String> = emptyList(),
  val language: String = "en",
  val publishedDate: String? = null,
  val pageCount: Int? = null,
  val coverUrl: String? = null,
  val downloadOptions: List<BookDownloadOption> = emptyList(),
  val previewUrl: String? = null,
  val buyUrl: String? = null,
  val formattedPrice: String? = null,
  val currency: String? = null,
  val isFree: Boolean = true,
  val isDrmProtected: Boolean = false,
  val accessLabel: String = "Open Access",
  val license: String? = null,
  val fileSizeBytes: Long? = null,
  val downloadCount: Int? = null,
  val additionalSources: List<String> = emptyList(),
  val likesCount: Int? = null,
  val likesSource: String? = null,
  val viewsCount: Int? = null,
  val viewsSource: String? = null,
  val downloadsSource: String? = null,
  val averageRating: Double? = null,
  val ratingsCount: Int? = null,
  val ratingsSource: String? = null,
  val citationsOrReadsCount: Int? = null,
  val citationsSource: String? = null,
  val starsCount: Int? = null,
  val starsSource: String? = null,
  val readingLogAddsCount: Int? = null,
  val readingLogSource: String? = null,
  val wantToReadAddsCount: Int? = null,
  val wantToReadSource: String? = null,
  val editionsCount: Int? = null,
  val editionsSource: String? = null,
) {
  val hasAnyPopularityMetric: Boolean
    get() =
      (likesCount != null && likesCount > 0) ||
        (viewsCount != null && viewsCount > 0) ||
        (downloadCount != null && downloadCount > 0) ||
        (averageRating != null && averageRating > 0.0) ||
        (citationsOrReadsCount != null && citationsOrReadsCount > 0) ||
        (starsCount != null && starsCount > 0) ||
        (readingLogAddsCount != null && readingLogAddsCount > 0) ||
        (wantToReadAddsCount != null && wantToReadAddsCount > 0) ||
        (editionsCount != null && editionsCount > 0)

  fun weightedRatingScore(): Double {
    val raw = averageRating?.takeIf { it > 0.0 } ?: return 0.0
    val clamped = raw.coerceIn(0.0, 5.0)
    val count = ratingsCount?.takeIf { it > 0 }?.toDouble() ?: 3.0
    val priorWeight = 10.0
    val priorMean = 3.5
    return ((count * clamped) + (priorWeight * priorMean)) / (count + priorWeight)
  }

  fun comparablePopularityScore(): Double {
    var weightedSum = 0.0
    var totalWeight = 0.0
    var presentSignals = 0

    likesCount?.takeIf { it > 0 }?.let { likes ->
      val norm = (kotlin.math.ln(1.0 + likes) / kotlin.math.ln(1.0 + 5_000.0)).coerceIn(0.0, 1.0)
      weightedSum += norm * 1.0
      totalWeight += 1.0
      presentSignals++
    }
    starsCount?.takeIf { it > 0 }?.let { stars ->
      val norm = (kotlin.math.ln(1.0 + stars) / kotlin.math.ln(1.0 + 10_000.0)).coerceIn(0.0, 1.0)
      weightedSum += norm * 0.95
      totalWeight += 0.95
      presentSignals++
    }
    viewsCount?.takeIf { it > 0 }?.let { views ->
      val norm = (kotlin.math.ln(1.0 + views) / kotlin.math.ln(1.0 + 100_000.0)).coerceIn(0.0, 1.0)
      weightedSum += norm * 1.0
      totalWeight += 1.0
      presentSignals++
    }
    downloadCount?.takeIf { it > 0 }?.let { downloads ->
      val norm = (kotlin.math.ln(1.0 + downloads) / kotlin.math.ln(1.0 + 50_000.0)).coerceIn(0.0, 1.0)
      weightedSum += norm * 1.0
      totalWeight += 1.0
      presentSignals++
    }
    if (averageRating != null && averageRating > 0.0) {
      val norm = (weightedRatingScore() / 5.0).coerceIn(0.0, 1.0)
      weightedSum += norm * 0.95
      totalWeight += 0.95
      presentSignals++
    }
    citationsOrReadsCount?.takeIf { it > 0 }?.let { citations ->
      val norm = (kotlin.math.ln(1.0 + citations) / kotlin.math.ln(1.0 + 5_000.0)).coerceIn(0.0, 1.0)
      weightedSum += norm * 0.90
      totalWeight += 0.90
      presentSignals++
    }
    readingLogAddsCount?.takeIf { it > 0 }?.let { logs ->
      val norm = (kotlin.math.ln(1.0 + logs) / kotlin.math.ln(1.0 + 20_000.0)).coerceIn(0.0, 1.0)
      weightedSum += norm * 0.85
      totalWeight += 0.85
      presentSignals++
    }
    wantToReadAddsCount?.takeIf { it > 0 }?.let { wants ->
      val norm = (kotlin.math.ln(1.0 + wants) / kotlin.math.ln(1.0 + 10_000.0)).coerceIn(0.0, 1.0)
      weightedSum += norm * 0.85
      totalWeight += 0.85
      presentSignals++
    }
    editionsCount?.takeIf { it > 0 }?.let { editions ->
      val norm = (kotlin.math.ln(1.0 + editions) / kotlin.math.ln(1.0 + 200.0)).coerceIn(0.0, 1.0)
      weightedSum += norm * 0.70
      totalWeight += 0.70
      presentSignals++
    }
    if (presentSignals == 0 || totalWeight <= 0.0) return 0.0
    val base = weightedSum / totalWeight
    val corroboration = (presentSignals - 1) * 0.03
    return (base + corroboration).coerceIn(0.0, 1.0)
  }
  val primaryAuthor: String
    get() = authors.firstOrNull()?.takeIf { it.isNotBlank() } ?: "Unknown Author"

  val isRtlLanguage: Boolean
    get() =
      language.startsWith("ar", ignoreCase = true) ||
        language.startsWith("fa", ignoreCase = true) ||
        language.startsWith("he", ignoreCase = true) ||
        language.startsWith("ur", ignoreCase = true) ||
        containsArabicScript(title)

  val publishedYearInt: Int?
    get() = parsePublishedYearFast(publishedDate)

  val dedupKey: String
    get() {
      val isbn = isbn13?.filter { it.isDigit() }?.takeIf { it.length >= 10 }
        ?: isbn10?.filter { it.isDigit() || it == 'X' || it == 'x' }?.takeIf { it.length >= 10 }
      if (isbn != null) return "isbn:$isbn"
      val normTitle = normalizeForDedup(title)
      val normAuthor = normalizeForDedup(primaryAuthor)
      return "ta:$normTitle|$normAuthor"
    }

  val hasDownloadableFile: Boolean
    get() = downloadOptions.any {
      it.format == BookFormat.EPUB ||
        it.format == BookFormat.PDF ||
        it.format == BookFormat.TXT ||
        it.format == BookFormat.HTML
    }

  fun availabilityState(isDownloaded: Boolean): BookAvailabilityState =
    when {
      isDownloaded -> BookAvailabilityState.AVAILABLE_OFFLINE
      hasDownloadableFile -> BookAvailabilityState.DOWNLOADABLE
      isDrmProtected || (!isFree && buyUrl != null) -> BookAvailabilityState.PROVIDER_RESTRICTED
      else -> BookAvailabilityState.AVAILABLE_ONLINE
    }

  companion object {
    private fun parsePublishedYearFast(raw: String?): Int? {
      if (raw == null || raw.length < 4) return null
      val len = raw.length
      var i = 0
      while (i <= len - 4) {
        val c0 = raw[i]
        val c1 = raw[i + 1]
        val c2 = raw[i + 2]
        val c3 = raw[i + 3]
        if ((c0 == '1' || (c0 == '2' && c1 == '0')) &&
          c1 in '0'..'9' &&
          c2 in '0'..'9' &&
          c3 in '0'..'9'
        ) {
          val beforeOk = i == 0 || !(raw[i - 1].isLetterOrDigit() || raw[i - 1] == '_')
          val afterIdx = i + 4
          val afterOk = afterIdx == len || !(raw[afterIdx].isLetterOrDigit() || raw[afterIdx] == '_')
          if (beforeOk && afterOk) {
            return (c0 - '0') * 1000 + (c1 - '0') * 100 + (c2 - '0') * 10 + (c3 - '0')
          }
        }
        i++
      }
      return null
    }

    fun containsArabicScript(text: String): Boolean =
      text.any { ch -> ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' || ch in '\u08A0'..'\u08FF' }

    fun normalizeForDedup(raw: String): String {
      if (raw.isEmpty()) return ""
      val sb = StringBuilder(minOf(raw.length, 60))
      for (i in 0 until raw.length) {
        val ch = raw[i]
        if (ch.isLetter() || ch.isDigit()) {
          sb.append(ch.lowercaseChar())
          if (sb.length >= 60) break
        }
      }
      return sb.toString()
    }
  }
}

data class BookCategory(
  val id: String,
  val queryTerm: String,
  val labelEn: String,
  val labelAr: String,
  val labelFr: String,
)

object BookCategories {
  val defaults: List<BookCategory> =
    listOf(
      BookCategory("cs", "Computer Science", "Computer Science", "علوم الحاسوب", "Informatique"),
      BookCategory("programming", "Programming", "Programming", "البرمجة", "Programmation"),
      BookCategory("math", "Mathematics", "Mathematics", "الرياضيات", "Mathématiques"),
      BookCategory("science", "Science", "Science", "العلوم", "Sciences"),
      BookCategory("history", "History", "History", "التاريخ", "Histoire"),
      BookCategory("literature", "Literature", "Literature", "الأدب", "Littérature"),
      BookCategory("philosophy", "Philosophy", "Philosophy", "الفلسفة", "Philosophie"),
      BookCategory("education", "Education", "Education", "التعليم", "Éducation"),
      BookCategory("business", "Business", "Business", "الأعمال", "Affaires"),
      BookCategory("technology", "Technology", "Technology", "التكنولوجيا", "Technologie"),
      BookCategory("religion", "Religion", "Religion", "الدين والفكر", "Religions"),
      BookCategory("fiction", "Fiction", "Fiction", "الرواية والخيال", "Fiction"),
      BookCategory("language", "Language Learning", "Language Learning", "تعلم اللغات", "Langues"),
    )
}

enum class SourceAccessType(val label: String) {
  PUBLIC_DOMAIN("Public Domain"),
  OPEN_ACCESS("Open Access"),
  FREE("Free"),
  RESTRICTED("Restricted"),
}

enum class SourceFunctionalityStatus(val label: String) {
  FULLY_FUNCTIONAL("Functional"),
  SEARCH_ONLY("Search-Only"),
  RESTRICTED("Restricted"),
  UNAVAILABLE("Unavailable"),
}

enum class LibraryCategory(
  val id: String,
  val titleEn: String,
  val titleAr: String,
  val titleFr: String,
  val descEn: String,
  val descAr: String,
  val descFr: String,
  val defaultQuery: String,
  val sampleQueries: List<String>,
) {
  MATH_STATS(
    id = "math_stats",
    titleEn = "Mathematics & Statistics",
    titleAr = "الرياضيات والإحصاء",
    titleFr = "Mathématiques & Statistiques",
    descEn = "Algebra, calculus, geometry, probability, logic & Exo7/Numdam",
    descAr = "الجبر، التحليل، الهندسة، الاحتمالات، والمنطق الرياضي",
    descFr = "Algèbre, analyse, géométrie, probabilités, Exo7 & Numdam",
    defaultQuery = "Algebra",
    sampleQueries = listOf("Exo7 Math", "Linear Algebra", "Calculus", "Probability", "Topology"),
  ),
  CS_PROGRAMMING(
    id = "cs_programming",
    titleEn = "CS & Programming",
    titleAr = "علوم الحاسوب والبرمجة",
    titleFr = "Informatique & Code",
    descEn = "Algorithms, Python, systems, databases, AI & DBLP",
    descAr = "الخوارزميات، بايثون، قواعد البيانات، الأنظمة، والذكاء الاصطناعي",
    descFr = "Algorithmes, Python, systèmes, IA, INRIA & DBLP",
    defaultQuery = "Python",
    sampleQueries = listOf("Python", "Algorithms", "Data Structures", "Operating Systems", "Deep Learning"),
  ),
  SCIENCE_ENGINEERING(
    id = "science_engineering",
    titleEn = "Science & Engineering",
    titleAr = "العلوم والهندسة",
    titleFr = "Sciences & Ingénierie",
    descEn = "Physics, chemistry, biology, electronics, space & CERN/NASA",
    descAr = "الفيزياء، الكيمياء، الأحياء، الإلكترونيات، الفلك والهندسة",
    descFr = "Physique, chimie, biologie, espace, CERN & NASA",
    defaultQuery = "Quantum Physics",
    sampleQueries = listOf("Quantum Physics", "Biology", "Aerospace", "Chemistry", "Thermodynamics"),
  ),
  ACADEMIC_RESEARCH(
    id = "academic_research",
    titleEn = "Academic Research & Theses",
    titleAr = "الأبحاث والرسائل الجامعية",
    titleFr = "Recherche & Thèses",
    descEn = "University archives, doctoral theses, preprints & monographs",
    descAr = "أطروحات الدكتوراه، منشورات الجامعات، والأرشيفات العلمية",
    descFr = "Thèses de doctorat, archives HAL, Harvard, MIT & Theses.fr",
    defaultQuery = "Machine Learning",
    sampleQueries = listOf("Thesis", "Machine Learning", "Cryptography", "Climate Policy", "Monograph"),
  ),
  OPEN_TEXTBOOKS(
    id = "open_textbooks",
    titleEn = "Open Textbooks & Education",
    titleAr = "الكتب الدراسية المفتوحة",
    titleFr = "Manuels & Éducation",
    descEn = "University textbooks, open courses, OpenStax & MIT OCW",
    descAr = "كتب جامعية مجانية، مناهج مفتوحة، ومقررات دراسية",
    descFr = "Manuels universitaires, cours ouverts, OpenStax & MIT",
    defaultQuery = "University Textbook",
    sampleQueries = listOf("OpenStax Calculus", "Intro to Physics", "Microeconomics", "Statistics Course"),
  ),
  ARABIC_LIBRARIES(
    id = "arabic_libraries",
    titleEn = "Arabic Libraries",
    titleAr = "المكتبات العربية",
    titleFr = "Bibliothèques Arabes",
    descEn = "Arabic literature, science, programming, books & heritage",
    descAr = "الأدب العربي، العلوم، البرمجة، والتراث العربي الموثق",
    descFr = "Littérature arabe, sciences, programmation et patrimoine",
    defaultQuery = "الأدب العربي",
    sampleQueries = listOf("ابن خلدون", "الأدب العربي", "تاريخ العلوم", "بايثون", "التفسير"),
  ),
  FRENCH_LIBRARIES(
    id = "french_libraries",
    titleEn = "French Libraries",
    titleAr = "المكتبات الفرنسية",
    titleFr = "Bibliothèques Françaises",
    descEn = "Cours Exo7, HAL, Persée, Érudit, OpenEdition & Theses.fr",
    descAr = "مقررات فرنسية، أبحاث HAL، Persée، وموسوعات مفتوحة",
    descFr = "Exo7, HAL, Persée, Érudit, OpenEdition & Theses.fr",
    defaultQuery = "Mathématiques",
    sampleQueries = listOf("Cours Algèbre", "Informatique", "Philosophie", "Histoire de France", "Analyse"),
  ),
  ENGLISH_LIBRARIES(
    id = "english_libraries",
    titleEn = "English Libraries",
    titleAr = "المكتبات الإنجليزية",
    titleFr = "Bibliothèques Anglaises",
    descEn = "English textbooks, tech publications, classics & university archives",
    descAr = "الكتب الإنجليزية، الكلاسيكيات، والمراجع الأكاديمية",
    descFr = "Manuels anglais, classiques, publications techniques & universités",
    defaultQuery = "Computer Science",
    sampleQueries = listOf("Classic Fiction", "Computer Science", "World History", "Philosophy", "Engineering"),
  ),
  HISTORY_HUMANITIES(
    id = "history_humanities",
    titleEn = "History & Humanities",
    titleAr = "التاريخ والعلوم الإنسانية",
    titleFr = "Histoire & Humanités",
    descEn = "History, philosophy, sociology, economics, law & culture",
    descAr = "التاريخ، الفلسفة، الجغرافيا، علم الاجتماع والسياسة",
    descFr = "Histoire, philosophie, sociologie, droit et études culturelles",
    defaultQuery = "World History",
    sampleQueries = listOf("World History", "Stoic Philosophy", "Sociology", "Economic Development"),
  ),
  LITERATURE_PUBLIC_DOMAIN(
    id = "literature_public_domain",
    titleEn = "Literature & Public Domain",
    titleAr = "الأدب والملك العام",
    titleFr = "Littérature & Domaine Public",
    descEn = "Novels, classics, poetry, audiobooks & Gutenberg/LibriVox",
    descAr = "الروايات العالمية، الشعر، الأدب الكلاسيكي والكتب الحرة",
    descFr = "Romans classiques, poésie, livres audio & domaine public",
    defaultQuery = "Classic Literature",
    sampleQueries = listOf("Jane Austen", "Victor Hugo", "Poetry", "Les Misérables", "Shakespeare"),
  ),
  ISLAMIC_HERITAGE(
    id = "islamic_heritage",
    titleEn = "Islamic Studies & Heritage",
    titleAr = "الدراسات الإسلامية والتراث",
    titleFr = "Études Islamiques & Patrimoine",
    descEn = "Quranic corpora, Hadith collections, history & Arabic manuscripts",
    descAr = "المصاحف الموثقة، كتب الحديث، التراث الإسلامي والمخطوطات",
    descFr = "Coran, Hadiths, histoire islamique et manuscrits arabes",
    defaultQuery = "القرآن",
    sampleQueries = listOf("القرآن", "حديث", "تاريخ إسلامي", "فقه", "Ibn Khaldun"),
  ),
  GENERAL_MULTIDISCIPLINARY(
    id = "general_multidisciplinary",
    titleEn = "General & Multidisciplinary",
    titleAr = "عام ومتعدد التخصصات",
    titleFr = "Général & Multidisciplinaire",
    descEn = "Broad global repositories spanning multiple disciplines",
    descAr = "مكتبات شاملة تغطي جميع التخصصات والعلوم",
    descFr = "Dépôts généraux couvrant l'ensemble des disciplines",
    defaultQuery = "Encyclopedia",
    sampleQueries = listOf("Encyclopedia", "Research Methods", "Data Science", "Architecture"),
  ),
  ;

  companion object {
    fun fromId(id: String?): LibraryCategory? = entries.firstOrNull { it.id == id }
  }
}

@Immutable
data class ProviderDescriptor(
  val id: String,
  val name: String,
  val tier: ProviderTier,
  val tagline: String,
  val supportedLanguages: List<String>,
  val supportsIsbn: Boolean,
  val requiresAuth: Boolean,
  val authNote: String,
  val isConfigured: Boolean = true,
  val isPublicApiAvailable: Boolean = true,
  val primaryCategory: LibraryCategory = LibraryCategory.GENERAL_MULTIDISCIPLINARY,
  val categories: Set<LibraryCategory> = setOf(primaryCategory),
  val supportedFormats: List<BookFormat> = listOf(BookFormat.PDF, BookFormat.EPUB),
  val accessType: SourceAccessType = SourceAccessType.OPEN_ACCESS,
  val functionalityStatus: SourceFunctionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
  val officialUrl: String = "",
  val adapterType: String = "BookProvider",
)

@Immutable
data class ProviderStatus(
  val providerId: String,
  val providerName: String,
  val tier: ProviderTier,
  val state: ProviderStatusState,
  val message: String,
  val resultCount: Int = 0,
  val latencyMs: Long = 0L,
)

data class SearchQuery(
  val query: String,
  val field: SearchField = SearchField.ALL,
  val language: LanguageFilter = LanguageFilter.ALL,
  val formatFilter: FormatFilter = FormatFilter.ALL,
  val availabilityFilter: AvailabilityFilter = AvailabilityFilter.ALL,
  val yearFilter: YearFilter = YearFilter.ALL,
  val providerIds: Set<String> = emptySet(),
  val priceFilter: PriceFilter = PriceFilter.ALL,
  val sortOption: SortOption = SortOption.RELEVANCE,
  val page: Int = 1,
  val tierScope: ProviderTier? = null,
  val categoryFilter: String = "",
  val authorFilter: String = "",
  val libraryCategoryId: String? = null,
  val accessTypeFilter: SourceAccessType? = null,
  val bypassCorrection: Boolean = false,
) {
  fun activeFilterCount(): Int {
    var count = 0
    if (field != SearchField.ALL) count++
    if (language != LanguageFilter.ALL) count++
    if (formatFilter != FormatFilter.ALL) count++
    if (availabilityFilter != AvailabilityFilter.ALL) count++
    if (yearFilter != YearFilter.ALL) count++
    if (providerIds.isNotEmpty()) count++
    if (priceFilter != PriceFilter.ALL) count++
    if (sortOption != SortOption.RELEVANCE) count++
    if (categoryFilter.isNotBlank()) count++
    if (authorFilter.isNotBlank()) count++
    if (!libraryCategoryId.isNullOrBlank()) count++
    if (accessTypeFilter != null) count++
    return count
  }
}

data class ProviderSearchResult(
  val providerId: String,
  val providerName: String,
  val tier: ProviderTier,
  val items: List<BookItem>,
  val hasMore: Boolean = false,
  val status: ProviderStatus,
)

@JsonClass(generateAdapter = true)
data class CachedSearchPayload(
  val books: List<BookItem>,
  val hasMore: Boolean,
)

data class UnifiedSearchResponse(
  val books: List<BookItem>,
  val providerStatuses: List<ProviderStatus>,
  val totalRawResults: Int,
  val fromCache: Boolean,
  val hasMore: Boolean,
  val elapsedMs: Long = 0L,
  val isPartial: Boolean = false,
  val revalidating: Boolean = false,
  val targetProviderCount: Int = providerStatuses.size,
  val exactMatches: List<BookItem> = books,
  val broaderResults: List<BookItem> = emptyList(),
  val originalQuery: String = "",
  val effectiveQuery: String = "",
  val spellingSuggestion: String? = null,
  val autoAppliedCorrection: Boolean = false,
  val detectedIntentLabel: String? = null,
  val noExactMatchesFound: Boolean = false,
)

@Immutable
data class LiveSuggestionsPayload(
  val matchingCachedBooks: List<BookItem> = emptyList(),
  val matchingTitles: List<String> = emptyList(),
  val matchingAuthors: List<String> = emptyList(),
  val matchingCategories: List<BookCategory> = emptyList(),
  val similarQueries: List<String> = emptyList(),
  val trendingQueries: List<String> = emptyList(),
)
