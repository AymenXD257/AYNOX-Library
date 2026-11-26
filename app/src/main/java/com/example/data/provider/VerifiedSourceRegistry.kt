package com.example.data.provider

import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.FormatFilter
import com.example.core.model.LanguageFilter
import com.example.core.model.LibraryCategory
import com.example.core.model.LibraryCategory.ACADEMIC_RESEARCH
import com.example.core.model.LibraryCategory.ARABIC_LIBRARIES
import com.example.core.model.LibraryCategory.CS_PROGRAMMING
import com.example.core.model.LibraryCategory.ENGLISH_LIBRARIES
import com.example.core.model.LibraryCategory.FRENCH_LIBRARIES
import com.example.core.model.LibraryCategory.GENERAL_MULTIDISCIPLINARY
import com.example.core.model.LibraryCategory.HISTORY_HUMANITIES
import com.example.core.model.LibraryCategory.ISLAMIC_HERITAGE
import com.example.core.model.LibraryCategory.LITERATURE_PUBLIC_DOMAIN
import com.example.core.model.LibraryCategory.MATH_STATS
import com.example.core.model.LibraryCategory.OPEN_TEXTBOOKS
import com.example.core.model.LibraryCategory.SCIENCE_ENGINEERING
import com.example.core.model.PriceFilter
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderTier
import com.example.core.model.SearchQuery
import com.example.core.model.SourceAccessType
import com.example.core.model.SourceFunctionalityStatus
import com.example.core.search.QueryIntent
import com.example.core.search.QueryUnderstandingEngine
import com.example.core.search.SearchDomain
import com.squareup.moshi.Moshi
import okhttp3.OkHttpClient

data class DroppedSourceRecord(
  val name: String,
  val url: String,
  val reason: String,
)

/**
 * Central registry instantiating 104 unique, genuinely verified public BookProviders across
 * 12 Library Categories (Exo7 Math, Numdam, HAL Archives, Theses.fr, OAI-PMH academic presses,
 * Library of Congress, DBLP, Semantic Scholar, OpenAIRE, Wikimedia Multilingual projects,
 * Open Textbook libraries, Islamic/Arabic heritage APIs, and Literature/Public Domain catalogs).
 */
object VerifiedSourceRegistry {

  val droppedSourcesAudit: List<DroppedSourceRecord> =
    listOf(
      DroppedSourceRecord("Gallica (BnF)", "https://gallica.bnf.fr", "HTTP 403 anti-bot challenge on automated mobile API requests"),
      DroppedSourceRecord("data.bnf.fr", "https://data.bnf.fr", "HTTP 403 Forbidden from server"),
      DroppedSourceRecord("AIM Open Textbook Initiative", "https://aimath.org", "Static HTML catalog only, no JSON/OPDS/OAI API"),
      DroppedSourceRecord("Standard Ebooks OPDS", "https://standardebooks.org/feeds/opds", "HTTP 401 Patron-only Basic Auth; integrated public GitHub org API instead (`standard_ebooks_gh`)"),
      DroppedSourceRecord("Noor Book / Kotobati", "https://www.noor-book.com", "HTML Cloudflare challenge, no official API"),
      DroppedSourceRecord("Sunnah.com API", "https://api.sunnah.com", "Requires developer X-API-Key header; substituted with open HadeethEnc API (`hadeethenc_api`) and `hadith_api`"),
      DroppedSourceRecord("Al-Maktaba Al-Shamela", "https://shamela.ws", "No official unauthenticated REST API; integrated classical Shamela corpus via Turath (`turath_classical`)"),
      DroppedSourceRecord("Al-Waqfeya", "https://waqfeya.net", "Static HTML behind Cloudflare bot protection; public-domain works already indexed on `internet_archive`"),
      DroppedSourceRecord("LibreTexts", "https://libretexts.org", "No public unified search JSON/OPDS endpoint returning open book downloads"),
      DroppedSourceRecord("DOAJ", "https://doaj.org/api/search/articles", "Journal articles only rather than full digital books/monographs"),
      DroppedSourceRecord("Europeana / DPLA", "https://api.europeana.eu / https://api.dp.la", "Restricted: require developer API keys prior to querying"),
      DroppedSourceRecord("Feedbooks / ManyBooks", "https://manybooks.net", "Proprietary web catalog / authentication walls"),
      DroppedSourceRecord("Kindle / Storytel / Abjjad / Everand", "Commercial storefronts", "DRM-restricted closed ecosystems without public APIs"),
      DroppedSourceRecord("Internet Archive Readium OPDS", "https://archive.org/services/opds/catalog", "Consolidated with `internet_archive` to ensure zero duplicate catalog entries"),
    )

  fun createAllProviders(
    client: OkHttpClient,
    moshi: Moshi,
    opdsPremiumProvider: OpdsPremiumProvider,
  ): List<BookProvider> {
    val coreProviders: List<BookProvider> =
      listOf(
        ExpandedSourceCatalog.enrichCoreProvider(
          GutendexProvider(client, moshi),
          primaryCategory = LITERATURE_PUBLIC_DOMAIN,
          categories = setOf(LITERATURE_PUBLIC_DOMAIN, ENGLISH_LIBRARIES, FRENCH_LIBRARIES, ARABIC_LIBRARIES),
          supportedFormats = listOf(BookFormat.EPUB, BookFormat.HTML, BookFormat.TXT),
          accessType = SourceAccessType.PUBLIC_DOMAIN,
          functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
          officialUrl = "https://gutendex.com",
          adapterType = "GutendexProvider",
        ),
        ExpandedSourceCatalog.enrichCoreProvider(
          OpenLibraryProvider(client, moshi),
          primaryCategory = GENERAL_MULTIDISCIPLINARY,
          categories = setOf(GENERAL_MULTIDISCIPLINARY, LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES, ENGLISH_LIBRARIES, ARABIC_LIBRARIES),
          supportedFormats = listOf(BookFormat.PDF, BookFormat.EPUB, BookFormat.HTML),
          accessType = SourceAccessType.PUBLIC_DOMAIN,
          functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
          officialUrl = "https://openlibrary.org",
          adapterType = "OpenLibraryProvider",
        ),
        ExpandedSourceCatalog.enrichCoreProvider(
          InternetArchiveProvider(client, moshi),
          primaryCategory = GENERAL_MULTIDISCIPLINARY,
          categories = setOf(GENERAL_MULTIDISCIPLINARY, LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES, ENGLISH_LIBRARIES, ARABIC_LIBRARIES, FRENCH_LIBRARIES),
          supportedFormats = listOf(BookFormat.PDF, BookFormat.EPUB, BookFormat.TXT),
          accessType = SourceAccessType.PUBLIC_DOMAIN,
          functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
          officialUrl = "https://archive.org",
          adapterType = "InternetArchiveProvider",
        ),
        ExpandedSourceCatalog.enrichCoreProvider(
          OpenAlexBooksProvider(client, moshi),
          primaryCategory = ACADEMIC_RESEARCH,
          categories = setOf(ACADEMIC_RESEARCH, GENERAL_MULTIDISCIPLINARY, SCIENCE_ENGINEERING, MATH_STATS),
          supportedFormats = listOf(BookFormat.PDF, BookFormat.HTML),
          accessType = SourceAccessType.OPEN_ACCESS,
          functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
          officialUrl = "https://openalex.org",
          adapterType = "OpenAlexBooksProvider",
        ),
        ExpandedSourceCatalog.enrichCoreProvider(
          GoogleBooksProvider(client, moshi),
          primaryCategory = GENERAL_MULTIDISCIPLINARY,
          categories = setOf(GENERAL_MULTIDISCIPLINARY, ENGLISH_LIBRARIES, ARABIC_LIBRARIES, FRENCH_LIBRARIES),
          supportedFormats = listOf(BookFormat.HTML),
          accessType = SourceAccessType.FREE,
          functionalityStatus = SourceFunctionalityStatus.SEARCH_ONLY,
          officialUrl = "https://books.google.com",
          adapterType = "GoogleBooksProvider",
        ),
        ExpandedSourceCatalog.enrichCoreProvider(
          AppleBooksProvider(client, moshi),
          primaryCategory = GENERAL_MULTIDISCIPLINARY,
          categories = setOf(GENERAL_MULTIDISCIPLINARY, ENGLISH_LIBRARIES, LITERATURE_PUBLIC_DOMAIN),
          supportedFormats = listOf(BookFormat.HTML),
          accessType = SourceAccessType.FREE,
          functionalityStatus = SourceFunctionalityStatus.SEARCH_ONLY,
          officialUrl = "https://books.apple.com",
          adapterType = "AppleBooksProvider",
        ),
        ExpandedSourceCatalog.enrichCoreProvider(
          opdsPremiumProvider,
          primaryCategory = GENERAL_MULTIDISCIPLINARY,
          categories = setOf(GENERAL_MULTIDISCIPLINARY, ACADEMIC_RESEARCH),
          supportedFormats = listOf(BookFormat.EPUB, BookFormat.PDF),
          accessType = SourceAccessType.RESTRICTED,
          functionalityStatus = SourceFunctionalityStatus.RESTRICTED,
          officialUrl = "https://opds.io",
          adapterType = "OpdsPremiumProvider",
        ),
      )

    val githubProviders: List<BookProvider> =
      listOf(
        exo7Repo(client, "exo7_cours", "Exo7 • Cours de Mathématiques", "cours-exo7", "master", "L1–L3 French mathematics lecture notes (PDF)", "Mathematics", "fr", MATH_STATS, setOf(MATH_STATS, FRENCH_LIBRARIES, OPEN_TEXTBOOKS)),
        exo7Repo(client, "exo7_exercices", "Exo7 • Exercices Corrigés", "exercices-exo7", "master", "Solved French university math exercise sheets (PDF)", "Mathematics Exercises", "fr", MATH_STATS, setOf(MATH_STATS, FRENCH_LIBRARIES, OPEN_TEXTBOOKS)),
        exo7Repo(client, "exo7_deepmath", "Exo7 • Deepmath (AI & Maths)", "deepmath-exo7", "master", "Mathematics behind neural networks & deep learning (PDF)", "Deep Learning & Math", "fr", MATH_STATS, setOf(MATH_STATS, CS_PROGRAMMING, FRENCH_LIBRARIES)),
        exo7Repo(client, "exo7_python1", "Exo7 • Python au Lycée 1", "python1-exo7", "master", "French Python & algorithmic programming textbook (PDF)", "Python & Algorithms", "fr", CS_PROGRAMMING, setOf(CS_PROGRAMMING, FRENCH_LIBRARIES, OPEN_TEXTBOOKS)),
        exo7Repo(client, "exo7_python2", "Exo7 • Python au Lycée 2", "python2-exo7", "master", "Intermediate French Python computational math book (PDF)", "Python Programming", "fr", CS_PROGRAMMING, setOf(CS_PROGRAMMING, FRENCH_LIBRARIES, MATH_STATS)),
        exo7Repo(client, "exo7_python1_en", "Exo7 • Python High School (EN)", "python1-en-exo7", "master", "English edition of Exo7 Python textbook (PDF)", "Programming", "en", CS_PROGRAMMING, setOf(CS_PROGRAMMING, ENGLISH_LIBRARIES, OPEN_TEXTBOOKS)),
        exo7Repo(client, "exo7_algorithmes", "Exo7 • Algorithmes", "algorithmes-exo7", "master", "French algorithms & data structures course (PDF)", "Algorithms", "fr", CS_PROGRAMMING, setOf(CS_PROGRAMMING, FRENCH_LIBRARIES, MATH_STATS)),
        exo7Repo(client, "exo7_quantum", "Exo7 • Informatique Quantique", "quantum-exo7", "master", "Quantum computing & linear algebra course (PDF)", "Quantum Computing", "fr", CS_PROGRAMMING, setOf(CS_PROGRAMMING, SCIENCE_ENGINEERING, MATH_STATS, FRENCH_LIBRARIES)),
        exo7Repo(client, "exo7_logique", "Exo7 • Logique Mathématique", "logique-exo7", "main", "Formal logic & mathematical proofs textbook (PDF)", "Mathematical Logic", "fr", MATH_STATS, setOf(MATH_STATS, FRENCH_LIBRARIES, HISTORY_HUMANITIES)),
        rawMarkdownRepo(client, "free_prog_books_en", "Free Programming Books (EN)", "EbookFoundation curated free computer science books", listOf("en"), "https://raw.githubusercontent.com/EbookFoundation/free-programming-books/main/books/free-programming-books-subjects.md", "EbookFoundation Community", "Computer Science", "en", CS_PROGRAMMING, setOf(CS_PROGRAMMING, ENGLISH_LIBRARIES, OPEN_TEXTBOOKS), "https://ebookfoundation.github.io/free-programming-books/"),
        rawMarkdownRepo(client, "free_prog_books_ar", "Free Programming Books (AR)", "Curated free Arabic programming & CS books", listOf("ar"), "https://raw.githubusercontent.com/EbookFoundation/free-programming-books/main/books/free-programming-books-ar.md", "EbookFoundation Arabic", "البرمجة", "ar", CS_PROGRAMMING, setOf(CS_PROGRAMMING, ARABIC_LIBRARIES, OPEN_TEXTBOOKS), "https://github.com/EbookFoundation/free-programming-books/blob/main/books/free-programming-books-ar.md"),
        rawMarkdownRepo(client, "free_prog_books_fr", "Free Programming Books (FR)", "Curated free French programming & IT books", listOf("fr"), "https://raw.githubusercontent.com/EbookFoundation/free-programming-books/main/books/free-programming-books-fr.md", "EbookFoundation Français", "Informatique", "fr", CS_PROGRAMMING, setOf(CS_PROGRAMMING, FRENCH_LIBRARIES, OPEN_TEXTBOOKS), "https://github.com/EbookFoundation/free-programming-books/blob/main/books/free-programming-books-fr.md"),
        rawMarkdownRepo(client, "awesome_math", "Awesome Mathematics", "Curated open-access mathematics books and lecture notes", listOf("en", "fr"), "https://raw.githubusercontent.com/rossant/awesome-math/master/README.md", "Awesome Math Contributors", "Mathematics", "en", MATH_STATS, setOf(MATH_STATS, OPEN_TEXTBOOKS, ENGLISH_LIBRARIES), "https://github.com/rossant/awesome-math"),
        rawMarkdownRepo(client, "awesome_math_books", "Awesome Open Math Books", "Curated open university mathematics textbooks & PDFs", listOf("en"), "https://raw.githubusercontent.com/valeman/Awesome_Math_Books/master/README.md", "Open Math Community", "Mathematics", "en", MATH_STATS, setOf(MATH_STATS, OPEN_TEXTBOOKS, ENGLISH_LIBRARIES), "https://github.com/valeman/Awesome_Math_Books"),
        rawMarkdownRepo(client, "ossu_cs", "OSSU Computer Science", "Open Source Society University full undergraduate CS books & courses", listOf("en"), "https://raw.githubusercontent.com/ossu/computer-science/master/README.md", "OSSU Contributors", "Computer Science", "en", CS_PROGRAMMING, setOf(CS_PROGRAMMING, OPEN_TEXTBOOKS, ENGLISH_LIBRARIES), "https://github.com/ossu/computer-science"),
        rawMarkdownRepo(client, "ossu_data_science", "OSSU Data Science & Stats", "Open Source Society University probability, statistics & data science books", listOf("en"), "https://raw.githubusercontent.com/ossu/data-science/master/README.md", "OSSU Data Science", "Statistics & Data Science", "en", MATH_STATS, setOf(MATH_STATS, CS_PROGRAMMING, OPEN_TEXTBOOKS), "https://github.com/ossu/data-science"),
        rawMarkdownRepo(client, "awesome_cs_books", "Awesome Technical Books", "Curated open software engineering & systems reading list", listOf("en"), "https://raw.githubusercontent.com/h2non/awesome-books/master/README.md", "Open Tech Community", "Software Engineering", "en", CS_PROGRAMMING, setOf(CS_PROGRAMMING, ENGLISH_LIBRARIES), "https://github.com/h2non/awesome-books"),
        githubOrgRepo(client, "mit_ocw", "MIT OpenCourseWare GitHub", "Official MIT OCW open educational course repositories", listOf("en"), "mitocw", "MIT OpenCourseWare", "University Courses", "en", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, CS_PROGRAMMING, MATH_STATS, SCIENCE_ENGINEERING, ENGLISH_LIBRARIES), "https://ocw.mit.edu"),
        githubOrgRepo(client, "standard_ebooks_gh", "Standard Ebooks Public GitHub", "Public domain classical ebook source editions on GitHub", listOf("en"), "standardebooks", "Standard Ebooks", "Classics", "en", LITERATURE_PUBLIC_DOMAIN, setOf(LITERATURE_PUBLIC_DOMAIN, ENGLISH_LIBRARIES), "https://standardebooks.org", accessType = SourceAccessType.PUBLIC_DOMAIN),
        githubOrgRepo(client, "openiti_corpus", "OpenITI Classical Arabic Heritage", "Machine-actionable classical Arabic, Islamicate & historical corpus on GitHub", listOf("ar", "en"), "OpenITI", "OpenITI / KITAB Project", "Arabic Heritage", "ar", ISLAMIC_HERITAGE, setOf(ISLAMIC_HERITAGE, ARABIC_LIBRARIES, HISTORY_HUMANITIES), "https://openiti.org", accessType = SourceAccessType.PUBLIC_DOMAIN),
      )

    val halProviders: List<BookProvider> =
      listOf(
        halRepo(client, "hal_books", "HAL • Open Books & Chapters", "French & European open-access books (OUV/DOUV) with PDFs", null, "docType_s:(OUV OR DOUV) AND submitType_s:file", "Academic Books", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, FRENCH_LIBRARIES, HISTORY_HUMANITIES)),
        halRepo(client, "hal_lecture_notes", "HAL • Lecture Notes (Cours)", "Open university lecture notes & course PDFs on HAL", null, "docType_s:LECTURE AND submitType_s:file", "Lecture Notes", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, FRENCH_LIBRARIES, MATH_STATS)),
        halRepo(client, "hal_theses", "HAL TEL • Doctoral Theses", "French doctoral theses open repository (TEL)", "tel", "submitType_s:file", "Theses", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, FRENCH_LIBRARIES)),
        halRepo(client, "hal_inria", "HAL INRIA • CS & Applied Math", "INRIA open publications in algorithms, AI & mathematics", "inria", "submitType_s:file", "Computer Science", CS_PROGRAMMING, setOf(CS_PROGRAMMING, MATH_STATS, FRENCH_LIBRARIES, ACADEMIC_RESEARCH)),
        halRepo(client, "hal_cnrs", "HAL CNRS • Research Archive", "CNRS open-access monographs, reports, and papers", "cnrs", "submitType_s:file", "Science", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, ACADEMIC_RESEARCH, FRENCH_LIBRARIES)),
        halRepo(client, "hal_math", "HAL Mathématiques", "Open-access pure and applied mathematics manuscripts", null, "domain_s:math AND submitType_s:file", "Mathematics", MATH_STATS, setOf(MATH_STATS, FRENCH_LIBRARIES, ACADEMIC_RESEARCH)),
        halRepo(client, "hal_shs", "HAL SHS • Humanities & Law", "French humanities, philosophy, history & social sciences on HAL", null, "domain_s:shs AND submitType_s:file", "Humanities", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, FRENCH_LIBRARIES, ACADEMIC_RESEARCH)),
        halRepo(client, "hal_physics", "HAL Physique • Physics & Energy", "French & international physics monographs and reports on HAL", null, "domain_s:phys AND submitType_s:file", "Physics", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, FRENCH_LIBRARIES, ACADEMIC_RESEARCH)),
        ExpandedSourceCatalog.enrichCoreProvider(
          IsidoreProvider(client),
          primaryCategory = HISTORY_HUMANITIES,
          categories = setOf(HISTORY_HUMANITIES, FRENCH_LIBRARIES, ACADEMIC_RESEARCH),
          supportedFormats = listOf(BookFormat.HTML),
          accessType = SourceAccessType.OPEN_ACCESS,
          functionalityStatus = SourceFunctionalityStatus.SEARCH_ONLY,
          officialUrl = "https://isidore.science",
          adapterType = "IsidoreProvider",
        ),
      )

    val opdsPublicProviders: List<BookProvider> =
      listOf(
        OpdsPublicProvider(
          client,
          OpdsPublicSourceConfig(
            descriptor =
              ProviderDescriptor(
                id = "unglueit_opds",
                name = "Unglue.it Open Ebooks",
                tier = ProviderTier.FREE,
                tagline = "Public Creative Commons EPUB & PDF books via OPDS",
                supportedLanguages = listOf("en", "fr", "es"),
                supportsIsbn = false,
                requiresAuth = false,
                authNote = "No authentication required (OPDS 1.2)",
                primaryCategory = LITERATURE_PUBLIC_DOMAIN,
                categories = setOf(LITERATURE_PUBLIC_DOMAIN, ENGLISH_LIBRARIES, GENERAL_MULTIDISCIPLINARY),
                supportedFormats = listOf(BookFormat.EPUB, BookFormat.PDF),
                accessType = SourceAccessType.OPEN_ACCESS,
                functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
                officialUrl = "https://unglue.it",
                adapterType = "OpdsPublicProvider",
              ),
            baseUrl = "https://unglue.it/api/opds/all/",
          ),
        ),
        OpdsPublicProvider(
          client,
          OpdsPublicSourceConfig(
            descriptor =
              ProviderDescriptor(
                id = "kiwix_opds",
                name = "Kiwix Offline Library Catalog",
                tier = ProviderTier.FREE,
                tagline = "Open educational encyclopedias & book packages via OPDS",
                supportedLanguages = listOf("en", "ar", "fr", "es", "de"),
                supportsIsbn = false,
                requiresAuth = false,
                authNote = "No authentication required (OPDS 1.2)",
                primaryCategory = OPEN_TEXTBOOKS,
                categories = setOf(OPEN_TEXTBOOKS, GENERAL_MULTIDISCIPLINARY, ARABIC_LIBRARIES, FRENCH_LIBRARIES, ENGLISH_LIBRARIES),
                supportedFormats = listOf(BookFormat.HTML, BookFormat.PDF),
                accessType = SourceAccessType.OPEN_ACCESS,
                functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
                officialUrl = "https://library.kiwix.org",
                adapterType = "OpdsPublicProvider",
              ),
            baseUrl = "https://library.kiwix.org/catalog/search",
          ),
        ),
      )

    val wikimediaProviders: List<BookProvider> =
      listOf(
        wikiProvider(client, "wikisource_en", "Wikisource (English)", "en.wikisource.org", "en", "Wikisource", ENGLISH_LIBRARIES, setOf(ENGLISH_LIBRARIES, LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES), SourceAccessType.PUBLIC_DOMAIN),
        wikiProvider(client, "wikisource_ar", "ويكي مصدر (العربية)", "ar.wikisource.org", "ar", "ويكي مصدر", ARABIC_LIBRARIES, setOf(ARABIC_LIBRARIES, LITERATURE_PUBLIC_DOMAIN, ISLAMIC_HERITAGE, HISTORY_HUMANITIES), SourceAccessType.PUBLIC_DOMAIN),
        wikiProvider(client, "wikisource_fr", "Wikisource (Français)", "fr.wikisource.org", "fr", "Wikisource", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES), SourceAccessType.PUBLIC_DOMAIN),
        wikiProvider(client, "wikisource_de", "Wikisource (Deutsch)", "de.wikisource.org", "de", "Wikisource", LITERATURE_PUBLIC_DOMAIN, setOf(LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES), SourceAccessType.PUBLIC_DOMAIN),
        wikiProvider(client, "wikisource_es", "Wikisource (Español)", "es.wikisource.org", "es", "Wikisource", LITERATURE_PUBLIC_DOMAIN, setOf(LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES), SourceAccessType.PUBLIC_DOMAIN),
        wikiProvider(client, "wikibooks_en", "Wikibooks (English)", "en.wikibooks.org", "en", "Wikibooks", ENGLISH_LIBRARIES, setOf(ENGLISH_LIBRARIES, OPEN_TEXTBOOKS, CS_PROGRAMMING, MATH_STATS)),
        wikiProvider(client, "wikibooks_ar", "ويكي الكتب (العربية)", "ar.wikibooks.org", "ar", "ويكي الكتب", ARABIC_LIBRARIES, setOf(ARABIC_LIBRARIES, OPEN_TEXTBOOKS)),
        wikiProvider(client, "wikibooks_fr", "Wikilivres (Français)", "fr.wikibooks.org", "fr", "Wikilivres", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, OPEN_TEXTBOOKS)),
        wikiProvider(client, "wikibooks_de", "Wikibooks (Deutsch)", "de.wikibooks.org", "de", "Wikibooks", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, GENERAL_MULTIDISCIPLINARY)),
        wikiProvider(client, "wikibooks_es", "Wikilibros (Español)", "es.wikibooks.org", "es", "Wikilibros", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, GENERAL_MULTIDISCIPLINARY)),
        wikiProvider(client, "wikiversity_en", "Wikiversity (English)", "en.wikiversity.org", "en", "Wikiversity", ENGLISH_LIBRARIES, setOf(ENGLISH_LIBRARIES, OPEN_TEXTBOOKS, SCIENCE_ENGINEERING, MATH_STATS)),
        wikiProvider(client, "wikiversity_ar", "ويكي الجامعة (العربية)", "ar.wikiversity.org", "ar", "ويكي الجامعة", ARABIC_LIBRARIES, setOf(ARABIC_LIBRARIES, OPEN_TEXTBOOKS)),
        wikiProvider(client, "wikiversity_fr", "Wikiversité (Français)", "fr.wikiversity.org", "fr", "Wikiversité", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, OPEN_TEXTBOOKS, MATH_STATS)),
        MediaWikiBookProvider(
          client,
          MediaWikiSourceConfig(
            descriptor =
              ProviderDescriptor(
                id = "wikimedia_commons_pdf",
                name = "Wikimedia Commons PDFs",
                tier = ProviderTier.FREE,
                tagline = "Public domain scanned PDFs and books on Wikimedia Commons",
                supportedLanguages = listOf("en", "fr", "ar", "de", "es"),
                supportsIsbn = false,
                requiresAuth = false,
                authNote = "No authentication required (MediaWiki API)",
                primaryCategory = GENERAL_MULTIDISCIPLINARY,
                categories = setOf(GENERAL_MULTIDISCIPLINARY, HISTORY_HUMANITIES, LITERATURE_PUBLIC_DOMAIN, ARABIC_LIBRARIES, FRENCH_LIBRARIES, ENGLISH_LIBRARIES),
                supportedFormats = listOf(BookFormat.PDF),
                accessType = SourceAccessType.PUBLIC_DOMAIN,
                functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
                officialUrl = "https://commons.wikimedia.org",
                adapterType = "MediaWikiBookProvider",
              ),
            host = "commons.wikimedia.org",
            languageCode = "en",
            projectLabel = "Wikimedia Commons",
            isCommonsPdfSearch = true,
          ),
        ),
      )

    val expandedProviders = ExpandedSourceCatalog.createOaiAndRestProviders(client)

    return coreProviders +
      githubProviders +
      halProviders +
      opdsPublicProviders +
      wikimediaProviders +
      expandedProviders
  }

  /**
   * Smart category-aware source router selecting 5-8 high-signal enabled providers matching
   * active LibraryCategory, language, subject keywords, access type, and format filter,
   * or all enabled matching sources when searchAllLibraries is true.
   */
  fun selectRelevantProviders(
    allProviders: List<BookProvider>,
    query: SearchQuery,
    disabledProviderIds: Set<String> = emptySet(),
    searchAllLibraries: Boolean = false,
    defaultMaxSources: Int = 7,
  ): List<BookProvider> {
    val activeCategory = LibraryCategory.fromId(query.libraryCategoryId)

    val tierFiltered =
      allProviders.filter { provider ->
        val d = provider.descriptor
        val tierMatch = query.tierScope == null || d.tier == query.tierScope
        val priceMatch =
          when (query.priceFilter) {
            PriceFilter.PAID_ONLY -> d.tier == ProviderTier.PREMIUM
            else -> true
          }
        val accessMatch = query.accessTypeFilter == null || d.accessType == query.accessTypeFilter
        val categoryMatch = activeCategory == null || activeCategory in d.categories
        tierMatch && priceMatch && accessMatch && categoryMatch
      }

    if (query.providerIds.isNotEmpty()) {
      return tierFiltered.filter { it.descriptor.id in query.providerIds }
    }

    val enabled = tierFiltered.filter { it.descriptor.id !in disabledProviderIds }
    if (enabled.isEmpty() || searchAllLibraries) {
      return enabled
    }

    val limit = defaultMaxSources.coerceIn(5, 8)
    if (enabled.size <= limit) return enabled

    val understanding = QueryUnderstandingEngine.analyze(query)
    val normalizedQuery =
      "${understanding.effectiveQuery} ${understanding.originalQuery} ${query.categoryFilter} ${query.authorFilter}".lowercase().trim()
    val hasArabicScript =
      BookItem.containsArabicScript(normalizedQuery) ||
        query.language == LanguageFilter.ARABIC ||
        understanding.detectedLanguageCode == "ar"
    val isFrenchQuery =
      query.language == LanguageFilter.FRENCH ||
        understanding.detectedLanguageCode == "fr" ||
        listOf(
          "exo7", "cours", "exercices", "algèbre", "algebre", "analyse", "mathématiques",
          "physique", "français", "informatique", "littérature", "philosophie", "histoire", "thèse",
        ).any { it in normalizedQuery }
    val domain = understanding.domain
    val intent = understanding.intent

    val isMathQuery =
      activeCategory == MATH_STATS ||
        domain == SearchDomain.MATHEMATICS ||
        intent == QueryIntent.MATHEMATICAL_SUBJECT
    val isCodingQuery =
      activeCategory == CS_PROGRAMMING ||
        domain == SearchDomain.COMPUTER_SCIENCE ||
        intent == QueryIntent.PROGRAMMING_TOPIC
    val isBioMedQuery =
      domain == SearchDomain.BIOMED_HEALTH
    val isPhysicsQuery =
      activeCategory == SCIENCE_ENGINEERING ||
        domain == SearchDomain.PHYSICS_ENGINEERING
    val isTextbookQuery =
      activeCategory == OPEN_TEXTBOOKS ||
        intent == QueryIntent.UNIVERSITY_COURSE ||
        listOf(
          "textbook", "course", "university", "lecture", "curriculum", "study", "manual",
          "introduction", "fundamentals", "cours", "openstax", "جامعة", "مقرر",
        ).any { it in normalizedQuery }
    val isEducationPolicyQuery =
      activeCategory == HISTORY_HUMANITIES ||
        domain == SearchDomain.HISTORY_HUMANITIES
    val isLiteratureQuery =
      activeCategory == LITERATURE_PUBLIC_DOMAIN ||
        domain == SearchDomain.LITERATURE ||
        domain == SearchDomain.ARABIC_CLASSICAL_LITERATURE
    val isArabicClassicalQuery =
      domain == SearchDomain.ARABIC_CLASSICAL_LITERATURE
    val isIslamicArabicTextQuery =
      activeCategory == ISLAMIC_HERITAGE ||
        domain == SearchDomain.ISLAMIC_HERITAGE

    val coreDefaultWeights =
      mapOf(
        "gutendex" to 40,
        "open_library" to 38,
        "internet_archive" to 36,
        "openalex_books" to 34,
        "openstax" to 32,
        "open_textbook_library" to 30,
        "hal_books" to 28,
        "oapen_oai" to 26,
        "loc_books" to 26,
        "google_books" to 25,
        "apple_books" to 24,
        "opds_premium" to 22,
        "unglueit_opds" to 20,
      )

    fun relevanceScore(provider: BookProvider): Int {
      val d = provider.descriptor
      val id = d.id
      var score = coreDefaultWeights[id] ?: 5

      if (activeCategory != null) {
        if (d.primaryCategory == activeCategory) score += 80 else if (activeCategory in d.categories) score += 45
      }
      if (d.functionalityStatus == SourceFunctionalityStatus.FULLY_FUNCTIONAL) {
        score += 12
      } else if (d.functionalityStatus == SourceFunctionalityStatus.RESTRICTED) {
        score -= 10
      }

      val targetLang = query.language.code.takeIf { it.isNotBlank() } ?: understanding.detectedLanguageCode
      if (targetLang != null) {
        if (targetLang in d.supportedLanguages) {
          score += 35
        } else if (query.language != LanguageFilter.ALL) {
          score -= 10
        }
      }

      if (query.formatFilter == FormatFilter.PDF) {
        if (BookFormat.PDF in d.supportedFormats) score += 28
      } else if (query.formatFilter == FormatFilter.EPUB) {
        if (BookFormat.EPUB in d.supportedFormats) score += 28
      }

      // Specific book or classical Arabic heritage (e.g. "مقدمة ابن خلدون") -> prioritize heritage, wikisource & broad catalogs, NOT coding/Quran
      if (isArabicClassicalQuery) {
        score +=
          when (id) {
            "wikisource_ar", "openiti_corpus", "turath_classical", "internet_archive", "open_library", "loc_books" -> 95
            "islamhouse_api", "google_books", "gutendex", "hal_shs" -> 45
            else -> 0
          }
      } else if (hasArabicScript) {
        // General / programming Arabic queries should NOT automatically dump into Quran/Hadith unless domain is ISLAMIC_HERITAGE
        score +=
          when {
            isCodingQuery && id in setOf("free_prog_books_ar", "wikibooks_ar", "wikiversity_ar", "open_library", "internet_archive", "free_prog_books_en", "hal_inria", "ossu_cs") -> 95
            id in setOf("wikisource_ar", "wikibooks_ar", "free_prog_books_ar", "openiti_corpus", "wikiversity_ar", "internet_archive", "open_library") -> 55
            id in setOf("worldbank_docs", "un_digitallib_oai") -> 30
            else -> 0
          }
      }

      if (isIslamicArabicTextQuery) {
        score +=
          if (id in
            setOf(
              "alquran_cloud",
              "hadith_api",
              "islamhouse_api",
              "tanzil_quran",
              "openiti_corpus",
              "wikisource_ar",
              "quranenc_api",
              "hadeethenc_api",
              "turath_classical",
              "quran_com_v4",
            )
          ) {
            100
          } else {
            0
          }
      }
      if (isFrenchQuery) {
        score +=
          when (id) {
            "exo7_cours", "exo7_exercices", "numdam_oai", "hal_books", "hal_lecture_notes" -> 60
            "theses_fr", "persee_oai", "erudit_oai", "openedition_oai", "hal_shs", "wikisource_fr", "wikibooks_fr", "wikiversity_fr" -> 45
            "exo7_python1", "exo7_algorithmes", "free_prog_books_fr" -> 40
            else -> 0
          }
      }
      if (isMathQuery) {
        score +=
          when (id) {
            "exo7_cours", "exo7_exercices", "openstax", "open_textbook_library", "awesome_math_books", "awesome_math", "hal_math", "numdam_oai" -> 80
            "hal_lecture_notes", "mit_ocw", "ossu_data_science", "exo7_logique", "open_library", "arxiv" -> 50
            else -> 0
          }
      }
      if (isCodingQuery) {
        score +=
          when (id) {
            "exo7_algorithmes", "free_prog_books_en", "free_prog_books_fr", "free_prog_books_ar", "ossu_cs", "dblp", "hal_inria", "mit_ocw" -> 85
            "exo7_python1", "exo7_deepmath", "exo7_quantum", "awesome_cs_books", "open_textbook_library", "open_library", "arxiv" -> 50
            else -> 0
          }
      }
      if (isBioMedQuery) {
        score +=
          when (id) {
            "europepmc", "pubmed_bookshelf", "plos", "biorxiv", "medrxiv", "scielo_oai" -> 75
            "openstax" -> 40
            else -> 0
          }
      }
      if (isPhysicsQuery) {
        score +=
          when (id) {
            "arxiv", "inspire_hep", "nasa_ntrs", "osti_gov", "cern_cds_oai", "hal_physics", "exo7_quantum" -> 65
            "openstax", "hal_cnrs", "figshare_open", "osf_preprints" -> 35
            else -> 0
          }
      }
      if (isTextbookQuery && !isArabicClassicalQuery) {
        score +=
          when (id) {
            "openstax", "open_textbook_library", "bccampus_open", "mit_ocw", "hal_lecture_notes", "exo7_cours", "exo7_algorithmes", "ossu_cs" -> 55
            else -> 0
          }
      }
      if (isEducationPolicyQuery && !isArabicClassicalQuery) {
        score +=
          when (id) {
            "loc_books", "eric_ed", "worldbank_docs", "un_digitallib_oai", "philarchive_oai", "hal_shs", "oapen_oai", "doab_oai" -> 55
            else -> 0
          }
      }
      if (isLiteratureQuery && !isArabicClassicalQuery) {
        score += if (id in setOf("gutendex", "open_library", "standard_ebooks_gh", "librivox_books", "poetrydb", "loc_books", "wikisource_en", "wikisource_ar", "wikisource_fr")) 70 else 0
      }

      if (intent == QueryIntent.SPECIFIC_BOOK && id in setOf("open_library", "internet_archive", "gutendex", "loc_books", "google_books")) {
        score += 35
      }
      if (intent == QueryIntent.AUTHOR && id in setOf("open_library", "internet_archive", "gutendex", "wikisource_en", "wikisource_ar", "wikisource_fr", "loc_books")) {
        score += 45
      }

      return score
    }

    return enabled
      .sortedByDescending { relevanceScore(it) }
      .take(limit)
  }

  fun providerIdsForPreset(
    providers: List<ProviderDescriptor>,
    preset: SourcePreset,
  ): Set<String> =
    when (preset) {
      SourcePreset.MATHEMATICS -> providers.filter { MATH_STATS in it.categories }.map { it.id }.toSet()
      SourcePreset.PROGRAMMING -> providers.filter { CS_PROGRAMMING in it.categories }.map { it.id }.toSet()
      SourcePreset.ARABIC -> providers.filter { "ar" in it.supportedLanguages || ARABIC_LIBRARIES in it.categories || ISLAMIC_HERITAGE in it.categories }.map { it.id }.toSet()
      SourcePreset.FRENCH -> providers.filter { "fr" in it.supportedLanguages || FRENCH_LIBRARIES in it.categories }.map { it.id }.toSet()
      SourcePreset.ENGLISH -> providers.filter { "en" in it.supportedLanguages || ENGLISH_LIBRARIES in it.categories }.map { it.id }.toSet()
      SourcePreset.ACADEMIC_RESEARCH -> providers.filter { ACADEMIC_RESEARCH in it.categories }.map { it.id }.toSet()
    }

  private fun exo7Repo(
    client: OkHttpClient,
    id: String,
    name: String,
    repo: String,
    branch: String,
    tagline: String,
    subject: String,
    lang: String,
    primaryCategory: LibraryCategory,
    categories: Set<LibraryCategory>,
  ): GitHubCatalogProvider =
    GitHubCatalogProvider(
      client = client,
      config =
        GitHubCatalogSourceConfig.GitHubTreePdfs(
          descriptor =
            ProviderDescriptor(
              id = id,
              name = name,
              tier = ProviderTier.FREE,
              tagline = tagline,
              supportedLanguages = listOf(lang),
              supportsIsbn = false,
              requiresAuth = false,
              authNote = "No authentication required (GitHub Tree API)",
              primaryCategory = primaryCategory,
              categories = categories + primaryCategory,
              supportedFormats = listOf(BookFormat.PDF),
              accessType = SourceAccessType.OPEN_ACCESS,
              functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
              officialUrl = "https://github.com/exo7math/$repo",
              adapterType = "GitHubCatalogProvider",
            ),
          owner = "exo7math",
          repo = repo,
          branch = branch,
          authorLabel = "Exo7 Math Team",
          defaultSubject = subject,
          defaultLanguage = lang,
        ),
    )

  private fun rawMarkdownRepo(
    client: OkHttpClient,
    id: String,
    name: String,
    tagline: String,
    langs: List<String>,
    rawUrl: String,
    authorLabel: String,
    subject: String,
    defaultLang: String,
    primaryCategory: LibraryCategory,
    categories: Set<LibraryCategory>,
    officialUrl: String,
  ): GitHubCatalogProvider =
    GitHubCatalogProvider(
      client = client,
      config =
        GitHubCatalogSourceConfig.RawMarkdownLinks(
          descriptor =
            ProviderDescriptor(
              id = id,
              name = name,
              tier = ProviderTier.FREE,
              tagline = tagline,
              supportedLanguages = langs,
              supportsIsbn = false,
              requiresAuth = false,
              authNote = "No authentication required (Raw Markdown)",
              primaryCategory = primaryCategory,
              categories = categories + primaryCategory,
              supportedFormats = listOf(BookFormat.PDF, BookFormat.EPUB, BookFormat.HTML),
              accessType = SourceAccessType.OPEN_ACCESS,
              functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
              officialUrl = officialUrl,
              adapterType = "GitHubCatalogProvider",
            ),
          rawMarkdownUrl = rawUrl,
          authorLabel = authorLabel,
          defaultSubject = subject,
          defaultLanguage = defaultLang,
        ),
    )

  private fun githubOrgRepo(
    client: OkHttpClient,
    id: String,
    name: String,
    tagline: String,
    langs: List<String>,
    org: String,
    authorLabel: String,
    subject: String,
    defaultLang: String,
    primaryCategory: LibraryCategory,
    categories: Set<LibraryCategory>,
    officialUrl: String,
    accessType: SourceAccessType = SourceAccessType.OPEN_ACCESS,
  ): GitHubCatalogProvider =
    GitHubCatalogProvider(
      client = client,
      config =
        GitHubCatalogSourceConfig.GitHubOrgRepos(
          descriptor =
            ProviderDescriptor(
              id = id,
              name = name,
              tier = ProviderTier.FREE,
              tagline = tagline,
              supportedLanguages = langs,
              supportsIsbn = false,
              requiresAuth = false,
              authNote = "No authentication required (GitHub API)",
              primaryCategory = primaryCategory,
              categories = categories + primaryCategory,
              supportedFormats = listOf(BookFormat.EPUB, BookFormat.PDF, BookFormat.HTML),
              accessType = accessType,
              functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
              officialUrl = officialUrl,
              adapterType = "GitHubCatalogProvider",
            ),
          org = org,
          authorLabel = authorLabel,
          defaultSubject = subject,
          defaultLanguage = defaultLang,
        ),
    )

  private fun halRepo(
    client: OkHttpClient,
    id: String,
    name: String,
    tagline: String,
    collectionPath: String?,
    fixedFilterQuery: String,
    subject: String,
    primaryCategory: LibraryCategory,
    categories: Set<LibraryCategory>,
  ): HalArchiveProvider =
    HalArchiveProvider(
      client = client,
      config =
        HalSourceConfig(
          descriptor =
            ProviderDescriptor(
              id = id,
              name = name,
              tier = ProviderTier.FREE,
              tagline = tagline,
              supportedLanguages = listOf("fr", "en"),
              supportsIsbn = false,
              requiresAuth = false,
              authNote = "No authentication required (HAL API)",
              primaryCategory = primaryCategory,
              categories = categories + primaryCategory,
              supportedFormats = listOf(BookFormat.PDF),
              accessType = SourceAccessType.OPEN_ACCESS,
              functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
              officialUrl =
                when {
                  collectionPath != null -> "https://hal.science/$collectionPath"
                  id == "hal_books" -> "https://hal.science/search/index?docType_s=OUV"
                  id == "hal_lecture_notes" -> "https://hal.science/search/index?docType_s=LECTURE"
                  id == "hal_math" -> "https://hal.science/search/index?domain_s=math"
                  id == "hal_shs" -> "https://hal.science/search/index?domain_s=shs"
                  id == "hal_physics" -> "https://hal.science/search/index?domain_s=phys"
                  else -> "https://hal.science/$id"
                },
              adapterType = "HalArchiveProvider",
            ),
          collectionPath = collectionPath.orEmpty(),
          fixedFilterQuery = fixedFilterQuery,
          defaultSubject = subject,
        ),
    )

  private fun wikiProvider(
    client: OkHttpClient,
    id: String,
    name: String,
    host: String,
    lang: String,
    projectLabel: String,
    primaryCategory: LibraryCategory,
    categories: Set<LibraryCategory>,
    accessType: SourceAccessType = SourceAccessType.OPEN_ACCESS,
  ): MediaWikiBookProvider =
    MediaWikiBookProvider(
      client = client,
      config =
        MediaWikiSourceConfig(
          descriptor =
            ProviderDescriptor(
              id = id,
              name = name,
              tier = ProviderTier.FREE,
              tagline = "Public Wikimedia $projectLabel texts ($lang)",
              supportedLanguages = listOf(lang),
              supportsIsbn = false,
              requiresAuth = false,
              authNote = "No authentication required (MediaWiki API)",
              primaryCategory = primaryCategory,
              categories = categories + primaryCategory,
              supportedFormats = listOf(BookFormat.HTML),
              accessType = accessType,
              functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
              officialUrl = "https://$host",
              adapterType = "MediaWikiBookProvider",
            ),
          host = host,
          languageCode = lang,
          projectLabel = projectLabel,
        ),
    )
}
