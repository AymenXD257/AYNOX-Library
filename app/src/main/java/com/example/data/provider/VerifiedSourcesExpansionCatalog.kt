package com.example.data.provider

import com.example.core.model.BookFormat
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
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderTier
import com.example.core.model.SourceAccessType
import com.example.core.model.SourceFunctionalityStatus
import com.example.core.model.SourceFunctionalityStatus.FULLY_FUNCTIONAL
import com.example.core.model.SourceFunctionalityStatus.SEARCH_ONLY
import okhttp3.OkHttpClient

/**
 * Registers the remaining 56 verified expansion sources (8 DSpace 7 search repos, 24 REST/SRU/OSF/Feed
 * catalogs, 17 GitHub educational repositories, and 7 Wikimedia multilingual libraries) which
 * combine with VerifiedSourcesOaiCatalog (40) to bring AYNOX-Library from 104 to 200 sources.
 */
internal object VerifiedSourcesExpansionCatalog {

  fun createExpansionProviders(client: OkHttpClient): List<BookProvider> =
    VerifiedSourcesOaiCatalog.createOaiExpansionProviders(client) +
      dspace7Providers(client) +
      restAndFeedProviders(client) +
      githubExpansionProviders(client) +
      wikimediaExpansionProviders(client)

  private fun dspace7Providers(client: OkHttpClient): List<BookProvider> =
    listOf(
      ds7(client, "chlef_ds7", "Univ. Chlef • DSpace (DZ)", "https://dspace.univ-chlef.dz", "Hassiba Benbouali University of Chlef theses & monographs (AR/FR/EN)", listOf("ar", "fr", "en"), "Algerian Theses", "ar", ARABIC_LIBRARIES, setOf(ARABIC_LIBRARIES, FRENCH_LIBRARIES, ACADEMIC_RESEARCH, SCIENCE_ENGINEERING)),
      ds7(client, "tlemcen_ds7", "Univ. Tlemcen • DSpace (DZ)", "https://dspace.univ-tlemcen.dz", "Abou Bekr Belkaïd University of Tlemcen theses, science & law archive", listOf("fr", "ar", "en"), "Tlemcen Research", "fr", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, ARABIC_LIBRARIES, ACADEMIC_RESEARCH, MATH_STATS)),
      ds7(client, "batna1_ds7", "Univ. Batna 1 • DSpace (DZ)", "https://dspace.univ-batna.dz", "Université Batna 1 Hadj Lakhdar Arabic, Islamic & math theses", listOf("ar", "fr", "en"), "Batna Scholarship", "ar", ARABIC_LIBRARIES, setOf(ARABIC_LIBRARIES, ISLAMIC_HERITAGE, ACADEMIC_RESEARCH, FRENCH_LIBRARIES)),
      ds7(client, "enp_ds7", "ENP Algiers • Repository (DZ)", "https://repository.enp.edu.dz", "École Nationale Polytechnique d'Alger engineering, CS & math theses", listOf("fr", "en", "ar"), "Polytechnic Engineering", "fr", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, CS_PROGRAMMING, MATH_STATS, FRENCH_LIBRARIES, ACADEMIC_RESEARCH)),
      ds7(client, "tiaret_ds7", "Univ. Tiaret • DSpace (DZ)", "https://dspace.univ-tiaret.dz", "Université Ibn Khaldoun Tiaret theses across science, CS & humanities", listOf("ar", "fr", "en"), "Tiaret Research", "ar", ARABIC_LIBRARIES, setOf(ARABIC_LIBRARIES, FRENCH_LIBRARIES, ACADEMIC_RESEARCH, CS_PROGRAMMING)),
      ds7(client, "aub_ds7", "AUB • ScholarWorks (Beirut)", "https://scholarworks.aub.edu.lb", "American University of Beirut open theses & Middle Eastern scholarship", listOf("en", "ar"), "Beirut Scholarship", "en", ARABIC_LIBRARIES, setOf(ARABIC_LIBRARIES, ACADEMIC_RESEARCH, HISTORY_HUMANITIES, ENGLISH_LIBRARIES)),
      ds7(client, "najah_ds7", "An-Najah Univ. • Repository", "https://repository.najah.edu", "An-Najah National University open Arabic & science theses", listOf("ar", "en"), "Arabic Scholarship", "ar", ARABIC_LIBRARIES, setOf(ARABIC_LIBRARIES, ACADEMIC_RESEARCH, ISLAMIC_HERITAGE)),
      ds7(client, "georgia_tech_ds7", "Georgia Tech • SMARTech", "https://repository.gatech.edu", "Georgia Institute of Technology CS, engineering & math theses", listOf("en"), "Engineering & CS", "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, CS_PROGRAMMING, MATH_STATS, ACADEMIC_RESEARCH, ENGLISH_LIBRARIES)),
    )

  private fun restAndFeedProviders(client: OkHttpClient): List<BookProvider> =
    listOf(
      rest(client, "core_ac_uk", "CORE.ac.uk • Open Research", "https://api.core.ac.uk/v3/search/works", ExpansionRestKind.CORE_AC_UK, "World's largest aggregator of open-access research PDFs & books", listOf("en", "fr", "de", "es", "ar"), listOf(BookFormat.PDF, BookFormat.HTML), SourceAccessType.OPEN_ACCESS, FULLY_FUNCTIONAL, "https://core.ac.uk", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, GENERAL_MULTIDISCIPLINARY, SCIENCE_ENGINEERING, MATH_STATS)),
      rest(client, "zbmath_open", "zbMATH Open • Mathematics", "https://api.zbmath.org/v1/document/_search", ExpansionRestKind.ZBMATH_OPEN, "FIZ Karlsruhe & EMS authoritative mathematics & statistics index", listOf("en", "fr", "de"), listOf(BookFormat.HTML), SourceAccessType.OPEN_ACCESS, SEARCH_ONLY, "https://zbmath.org", MATH_STATS, setOf(MATH_STATS, ACADEMIC_RESEARCH, FRENCH_LIBRARIES)),
      rest(client, "nakala_fr", "NAKALA • Huma-Num (FR)", "https://api.nakala.fr/search", ExpansionRestKind.NAKALA_FR, "French CNRS Huma-Num repository for humanities, history & editions", listOf("fr", "en", "ar"), listOf(BookFormat.PDF, BookFormat.HTML), SourceAccessType.OPEN_ACCESS, FULLY_FUNCTIONAL, "https://nakala.fr", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, HISTORY_HUMANITIES, ACADEMIC_RESEARCH)),
      rest(client, "huggingface_papers", "Hugging Face • AI & ML Papers", "https://huggingface.co/api/daily_papers", ExpansionRestKind.HUGGINGFACE_PAPERS, "Curated machine learning & deep learning papers with arXiv PDFs", listOf("en"), listOf(BookFormat.PDF), SourceAccessType.OPEN_ACCESS, FULLY_FUNCTIONAL, "https://huggingface.co/papers", CS_PROGRAMMING, setOf(CS_PROGRAMMING, MATH_STATS, ACADEMIC_RESEARCH, SCIENCE_ENGINEERING)),
      rest(client, "pmlr_catalog", "PMLR • Machine Learning Vols", "https://proceedings.mlr.press/feed.xml", ExpansionRestKind.PMLR_RSS, "Proceedings of Machine Learning Research conference volumes", listOf("en"), listOf(BookFormat.HTML), SourceAccessType.OPEN_ACCESS, SEARCH_ONLY, "https://proceedings.mlr.press", CS_PROGRAMMING, setOf(CS_PROGRAMMING, MATH_STATS, ACADEMIC_RESEARCH)),
      rest(client, "ietf_rfc", "IETF RFCs • Internet Standards", "https://datatracker.ietf.org/api/v1/doc/document/", ExpansionRestKind.IETF_DATATRACKER, "Public-domain IETF networking, cryptography & web protocol PDFs", listOf("en"), listOf(BookFormat.PDF), SourceAccessType.PUBLIC_DOMAIN, FULLY_FUNCTIONAL, "https://datatracker.ietf.org", CS_PROGRAMMING, setOf(CS_PROGRAMMING, SCIENCE_ENGINEERING, OPEN_TEXTBOOKS)),
      rest(client, "mit_press_rss", "MIT Press • Open Catalog", "https://mitpress.mit.edu/feed/", ExpansionRestKind.MIT_PRESS_RSS, "MIT Press scholarly monographs, computing & cognitive science updates", listOf("en"), listOf(BookFormat.HTML), SourceAccessType.FREE, SourceFunctionalityStatus.UNAVAILABLE, "https://mitpress.mit.edu", ENGLISH_LIBRARIES, setOf(ENGLISH_LIBRARIES, CS_PROGRAMMING, SCIENCE_ENGINEERING, HISTORY_HUMANITIES)),
      rest(client, "gbif_biodiv", "GBIF • Biodiversity Literature", "https://api.gbif.org/v1/literature/search", ExpansionRestKind.GBIF_BIODIV, "Global Biodiversity Information Facility open ecology & biology works", listOf("en", "fr", "es"), listOf(BookFormat.HTML), SourceAccessType.OPEN_ACCESS, SEARCH_ONLY, "https://www.gbif.org/literature-tracking", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, ACADEMIC_RESEARCH)),
      rest(client, "dryad_api", "Dryad • Open Science Repository", "https://datadryad.org/api/v2/search", ExpansionRestKind.DRYAD_API, "Open-science research publications & scholarly datasets", listOf("en"), listOf(BookFormat.HTML), SourceAccessType.OPEN_ACCESS, SEARCH_ONLY, "https://datadryad.org", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, ACADEMIC_RESEARCH)),
      rest(client, "usgs_pubs", "USGS • Publications Warehouse", "https://pubs.er.usgs.gov/pubs-services/publication/", ExpansionRestKind.USGS_PUBS, "U.S. Geological Survey public-domain earth science & engineering PDFs", listOf("en"), listOf(BookFormat.PDF, BookFormat.HTML), SourceAccessType.PUBLIC_DOMAIN, FULLY_FUNCTIONAL, "https://pubs.usgs.gov", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, ENGLISH_LIBRARIES, ACADEMIC_RESEARCH)),
      rest(client, "clinicaltrials_gov", "NIH ClinicalTrials • Studies", "https://clinicaltrials.gov/api/v2/studies", ExpansionRestKind.CLINICALTRIALS, "NIH National Library of Medicine psychology & clinical research studies", listOf("en"), listOf(BookFormat.HTML), SourceAccessType.PUBLIC_DOMAIN, SEARCH_ONLY, "https://clinicaltrials.gov", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, SCIENCE_ENGINEERING)),
      rest(client, "pubchem_api", "NIH PubChem • Chemistry", "https://pubchem.ncbi.nlm.nih.gov/rest/pug/compound/name", ExpansionRestKind.PUBCHEM, "NCBI open chemical reference & molecular properties index", listOf("en"), listOf(BookFormat.HTML), SourceAccessType.PUBLIC_DOMAIN, SEARCH_ONLY, "https://pubchem.ncbi.nlm.nih.gov", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, OPEN_TEXTBOOKS)),
      rest(client, "quran_gading", "Quran Gading • Surahs & Tafsir", "https://api.quran.gading.dev/surah", ExpansionRestKind.QURAN_GADING, "Open Arabic Quran surah metadata and commentary catalog", listOf("ar", "en"), listOf(BookFormat.HTML), SourceAccessType.OPEN_ACCESS, SEARCH_ONLY, "https://api.quran.gading.dev", ISLAMIC_HERITAGE, setOf(ISLAMIC_HERITAGE, ARABIC_LIBRARIES)),
      rest(client, "quran_tafseer_api", "Open Tafsir Editions • التفسير", "https://cdn.jsdelivr.net/gh/spa5k/tafsir_api@main/tafsir/editions.json", ExpansionRestKind.QURAN_TAFSEER, "Classical Arabic & multilingual Quran Tafsir editions (Ibn Kathir, Tabari)", listOf("ar", "en"), listOf(BookFormat.HTML), SourceAccessType.OPEN_ACCESS, SEARCH_ONLY, "https://github.com/spa5k/tafsir_api", ISLAMIC_HERITAGE, setOf(ISLAMIC_HERITAGE, ARABIC_LIBRARIES, HISTORY_HUMANITIES)),
      rest(client, "sudoc_sru", "SUDOC • Catalogue Univ. (FR)", "https://www.sudoc.abes.fr/cbs/sru/", ExpansionRestKind.SRU_OAI_DC, "ABES French academic union library catalog via SRU", listOf("fr", "en", "ar"), listOf(BookFormat.HTML), SourceAccessType.FREE, SEARCH_ONLY, "https://www.sudoc.abes.fr", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, ACADEMIC_RESEARCH, HISTORY_HUMANITIES), defaultLang = "fr", extraParam = "pica.mti=", secondaryParam = "dc"),
      rest(client, "dnb_sru", "DNB • German National Library", "https://services.dnb.de/sru/dnb", ExpansionRestKind.SRU_OAI_DC, "Deutsche Nationalbibliothek bibliographic SRU catalog", listOf("de", "en"), listOf(BookFormat.HTML), SourceAccessType.FREE, SEARCH_ONLY, "https://www.dnb.de", GENERAL_MULTIDISCIPLINARY, setOf(GENERAL_MULTIDISCIPLINARY, HISTORY_HUMANITIES, ACADEMIC_RESEARCH), defaultLang = "de", secondaryParam = "oai_dc"),
      rest(client, "kb_nl_sru", "KB Netherlands • Royal Library", "https://jsru.kb.nl/sru/sru", ExpansionRestKind.SRU_OAI_DC, "Koninklijke Bibliotheek Dutch national bibliographic SRU catalog", listOf("en", "fr", "de"), listOf(BookFormat.HTML), SourceAccessType.FREE, SEARCH_ONLY, "https://www.kb.nl", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, GENERAL_MULTIDISCIPLINARY, LITERATURE_PUBLIC_DOMAIN), defaultLang = "en", extraParam = "dc.title=", secondaryParam = "dc"),
      osf(client, "psyarxiv_osf", "PsyArXiv • Psychology Archive", "psyarxiv", "Open-access cognitive, clinical & social psychology preprints", listOf("en"), "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, SCIENCE_ENGINEERING, OPEN_TEXTBOOKS)),
      osf(client, "edarxiv_osf", "EdArXiv • Educational Sciences", "edarxiv", "Open research archive for pedagogy, learning & education sciences", listOf("en"), "en", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, ACADEMIC_RESEARCH, HISTORY_HUMANITIES)),
      osf(client, "arabixiv_osf", "Arabixiv • Arabic Preprints", "arabixiv", "Open-access Arabic scholarly preprints across science & humanities", listOf("ar", "en", "fr"), "ar", ARABIC_LIBRARIES, setOf(ARABIC_LIBRARIES, ACADEMIC_RESEARCH, SCIENCE_ENGINEERING)),
      osf(client, "socarxiv_osf", "SocArXiv • Social Sciences", "socarxiv", "Open archive for sociology, history, law & political science", listOf("en"), "en", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, ACADEMIC_RESEARCH)),
      osf(client, "engrxiv_osf", "engrXiv • Engineering Archive", "engrxiv", "Open engineering preprints across civil, mechanical & electrical fields", listOf("en"), "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, MATH_STATS, ACADEMIC_RESEARCH)),
      osf(client, "eartharxiv_osf", "EarthArXiv • Earth & Climate", "eartharxiv", "Open geoscience, hydrology & environmental science manuscripts", listOf("en"), "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, ACADEMIC_RESEARCH)),
      osf(client, "lawarxiv_osf", "LawArXiv • Legal Scholarship", "lawarxiv", "Open-access legal studies, jurisprudence & constitutional monographs", listOf("en"), "en", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, ACADEMIC_RESEARCH)),
    )

  private fun githubExpansionProviders(client: OkHttpClient): List<BookProvider> =
    listOf(
      treePdf(client, "gh_stanford_cs221", "Stanford CS221 • AI Cheatsheets", "afshinea", "stanford-cs-221-artificial-intelligence", "master", "Stanford AI logic, search & probabilistic models PDFs", "Artificial Intelligence", "en", CS_PROGRAMMING, setOf(CS_PROGRAMMING, OPEN_TEXTBOOKS, MATH_STATS)),
      treePdf(client, "gh_stanford_cs229", "Stanford CS229 • ML (AR/EN/FR)", "afshinea", "stanford-cs-229-machine-learning", "master", "Multilingual machine learning PDFs in Arabic, French & English", "Machine Learning", "en", CS_PROGRAMMING, setOf(CS_PROGRAMMING, MATH_STATS, ARABIC_LIBRARIES, FRENCH_LIBRARIES, OPEN_TEXTBOOKS)),
      treePdf(client, "gh_stanford_cs230", "Stanford CS230 • Deep Learning", "afshinea", "stanford-cs-230-deep-learning", "master", "Deep learning, CNNs & sequence models study PDFs", "Deep Learning", "en", CS_PROGRAMMING, setOf(CS_PROGRAMMING, MATH_STATS, OPEN_TEXTBOOKS)),
      treePdf(client, "gh_think_python", "Think Python 2e (Allen Downey)", "AllenDowney", "ThinkPython2", "master", "Open-licensed Python textbook & glossaries (PDF)", "Python Programming", "en", CS_PROGRAMMING, setOf(CS_PROGRAMMING, OPEN_TEXTBOOKS, ENGLISH_LIBRARIES)),
      treePdf(client, "gh_think_stats", "Think Stats 2e (Allen Downey)", "AllenDowney", "ThinkStats2", "master", "Exploratory probability & statistics for programmers (PDF)", "Statistics & Probability", "en", MATH_STATS, setOf(MATH_STATS, CS_PROGRAMMING, OPEN_TEXTBOOKS, ENGLISH_LIBRARIES)),
      md(client, "gh_awesome_ml", "Awesome Machine Learning Books", "https://raw.githubusercontent.com/josephmisiti/awesome-machine-learning/master/books.md", "https://github.com/josephmisiti/awesome-machine-learning", "Curated open machine learning & statistics books", "Machine Learning", CS_PROGRAMMING, setOf(CS_PROGRAMMING, MATH_STATS, OPEN_TEXTBOOKS)),
      md(client, "gh_awesome_ai", "Awesome Artificial Intelligence", "https://raw.githubusercontent.com/owainlewis/awesome-artificial-intelligence/master/README.md", "https://github.com/owainlewis/awesome-artificial-intelligence", "Curated AI textbooks, papers & educational guides", "Artificial Intelligence", CS_PROGRAMMING, setOf(CS_PROGRAMMING, OPEN_TEXTBOOKS)),
      md(client, "gh_awesome_algo", "Awesome Algorithms Resources", "https://raw.githubusercontent.com/tayllan/awesome-algorithms/master/README.md", "https://github.com/tayllan/awesome-algorithms", "Algorithms, data structures & competitive programming books", "Algorithms", CS_PROGRAMMING, setOf(CS_PROGRAMMING, MATH_STATS, OPEN_TEXTBOOKS)),
      md(client, "gh_awesome_dl", "Awesome Deep Learning", "https://raw.githubusercontent.com/ChristosChristofidis/awesome-deep-learning/master/README.md", "https://github.com/ChristosChristofidis/awesome-deep-learning", "Deep learning textbooks, papers & tutorials", "Deep Learning", CS_PROGRAMMING, setOf(CS_PROGRAMMING, MATH_STATS)),
      md(client, "gh_awesome_nlp", "Awesome NLP & Computational Ling", "https://raw.githubusercontent.com/keon/awesome-nlp/master/README.md", "https://github.com/keon/awesome-nlp", "Natural language processing books, corpora & guides", "NLP", CS_PROGRAMMING, setOf(CS_PROGRAMMING, ENGLISH_LIBRARIES)),
      md(client, "gh_awesome_python", "Awesome Python Resources", "https://raw.githubusercontent.com/vinta/awesome-python/master/README.md", "https://github.com/vinta/awesome-python", "Python ecosystem guides, libraries & books", "Python", CS_PROGRAMMING, setOf(CS_PROGRAMMING, ENGLISH_LIBRARIES)),
      md(client, "gh_awesome_rust", "Awesome Rust Programming", "https://raw.githubusercontent.com/rust-unofficial/awesome-rust/main/README.md", "https://github.com/rust-unofficial/awesome-rust", "Rust systems programming manuals & open resources", "Rust", CS_PROGRAMMING, setOf(CS_PROGRAMMING, OPEN_TEXTBOOKS)),
      md(client, "gh_awesome_security", "Awesome Cybersecurity Books", "https://raw.githubusercontent.com/sbilly/awesome-security/master/README.md", "https://github.com/sbilly/awesome-security", "Information security, cryptography & network defense guides", "Cybersecurity", CS_PROGRAMMING, setOf(CS_PROGRAMMING, SCIENCE_ENGINEERING)),
      md(client, "gh_awesome_quantum", "Awesome Quantum Computing", "https://raw.githubusercontent.com/desireevl/awesome-quantum-computing/master/README.md", "https://github.com/desireevl/awesome-quantum-computing", "Quantum mechanics, quantum algorithms & open textbooks", "Quantum Computing", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, MATH_STATS, CS_PROGRAMMING)),
      md(client, "gh_cs_courses", "Awesome University CS Courses", "https://raw.githubusercontent.com/prakhar1989/awesome-courses/master/README.md", "https://github.com/prakhar1989/awesome-courses", "Open university lecture notes & CS syllabi worldwide", "Computer Science Courses", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, CS_PROGRAMMING, MATH_STATS)),
      md(client, "gh_physics_guide", "Open Physics Study Guide", "https://raw.githubusercontent.com/mikeroyal/Physics-Guide/main/README.md", "https://github.com/mikeroyal/Physics-Guide", "Classical mechanics, electromagnetism, relativity & quantum textbooks", "Physics", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, OPEN_TEXTBOOKS, MATH_STATS)),
      md(client, "gh_awesome_dh", "Awesome Digital Humanities", "https://raw.githubusercontent.com/dh-tech/awesome-digital-humanities/master/README.md", "https://github.com/dh-tech/awesome-digital-humanities", "History, literature archives & computational humanities tools", "Digital Humanities", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, LITERATURE_PUBLIC_DOMAIN)),
    )

  private fun wikimediaExpansionProviders(client: OkHttpClient): List<BookProvider> =
    listOf(
      wiki(client, "wikisource_it", "Wikisource (Italiano)", "it.wikisource.org", "it", "Wikisource", LITERATURE_PUBLIC_DOMAIN, setOf(LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES), SourceAccessType.PUBLIC_DOMAIN, FULLY_FUNCTIONAL, listOf(BookFormat.EPUB, BookFormat.HTML)),
      wiki(client, "wikisource_pt", "Wikisource (Português)", "pt.wikisource.org", "pt", "Wikisource", LITERATURE_PUBLIC_DOMAIN, setOf(LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES), SourceAccessType.PUBLIC_DOMAIN, FULLY_FUNCTIONAL, listOf(BookFormat.EPUB, BookFormat.HTML)),
      wiki(client, "wikibooks_pt", "Wikilivros (Português)", "pt.wikibooks.org", "pt", "Wikilivros", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, GENERAL_MULTIDISCIPLINARY), SourceAccessType.OPEN_ACCESS, SEARCH_ONLY),
      wiki(client, "wikiversity_de", "Wikiversity (Deutsch)", "de.wikiversity.org", "de", "Wikiversity", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, SCIENCE_ENGINEERING, MATH_STATS), SourceAccessType.OPEN_ACCESS, SEARCH_ONLY),
      wiki(client, "wikipedia_en", "Wikipedia (English Reference)", "en.wikipedia.org", "en", "Wikipedia", GENERAL_MULTIDISCIPLINARY, setOf(GENERAL_MULTIDISCIPLINARY, ENGLISH_LIBRARIES, HISTORY_HUMANITIES, SCIENCE_ENGINEERING), SourceAccessType.OPEN_ACCESS, SEARCH_ONLY),
      wiki(client, "wikipedia_ar", "ويكيبيديا (الموسوعة العربية)", "ar.wikipedia.org", "ar", "ويكيبيديا", ARABIC_LIBRARIES, setOf(ARABIC_LIBRARIES, GENERAL_MULTIDISCIPLINARY, HISTORY_HUMANITIES), SourceAccessType.OPEN_ACCESS, SEARCH_ONLY),
      wiki(client, "wikipedia_fr", "Wikipédia (Encyclopédie FR)", "fr.wikipedia.org", "fr", "Wikipédia", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, GENERAL_MULTIDISCIPLINARY, HISTORY_HUMANITIES), SourceAccessType.OPEN_ACCESS, SEARCH_ONLY),
    )

  private fun ds7(
    client: OkHttpClient,
    id: String,
    name: String,
    baseUrl: String,
    tagline: String,
    langs: List<String>,
    subject: String,
    defaultLang: String,
    primaryCategory: LibraryCategory,
    categories: Set<LibraryCategory>,
  ): ExpansionRestProvider =
    ExpansionRestProvider(
      client = client,
      config =
        ExpansionRestConfig(
          descriptor =
            ProviderDescriptor(
              id = id,
              name = name,
              tier = ProviderTier.FREE,
              tagline = tagline,
              supportedLanguages = langs,
              supportsIsbn = false,
              requiresAuth = false,
              authNote = "No authentication required (DSpace 7 REST API)",
              primaryCategory = primaryCategory,
              categories = categories + primaryCategory,
              supportedFormats = listOf(BookFormat.HTML),
              accessType = SourceAccessType.OPEN_ACCESS,
              functionalityStatus = SEARCH_ONLY,
              officialUrl = baseUrl,
              adapterType = "ExpansionRestProvider",
            ),
          kind = ExpansionRestKind.DSPACE7_SEARCH,
          endpointUrl = baseUrl,
          defaultSubject = subject,
          defaultLanguage = defaultLang,
        ),
    )

  private fun rest(
    client: OkHttpClient,
    id: String,
    name: String,
    endpointUrl: String,
    kind: ExpansionRestKind,
    tagline: String,
    langs: List<String>,
    formats: List<BookFormat>,
    accessType: SourceAccessType,
    status: SourceFunctionalityStatus,
    officialUrl: String,
    primaryCategory: LibraryCategory,
    categories: Set<LibraryCategory>,
    defaultLang: String = "en",
    extraParam: String = "",
    secondaryParam: String = "",
  ): ExpansionRestProvider =
    ExpansionRestProvider(
      client = client,
      config =
        ExpansionRestConfig(
          descriptor =
            ProviderDescriptor(
              id = id,
              name = name,
              tier = ProviderTier.FREE,
              tagline = tagline,
              supportedLanguages = langs,
              supportsIsbn = false,
              requiresAuth = false,
              authNote = "No authentication required",
              primaryCategory = primaryCategory,
              categories = categories + primaryCategory,
              supportedFormats = formats,
              accessType = accessType,
              functionalityStatus = status,
              officialUrl = officialUrl,
              adapterType = "ExpansionRestProvider",
            ),
          kind = kind,
          endpointUrl = endpointUrl,
          defaultSubject = primaryCategory.titleEn,
          defaultLanguage = defaultLang,
          extraParam = extraParam,
          secondaryParam = secondaryParam,
        ),
    )

  private fun osf(
    client: OkHttpClient,
    id: String,
    name: String,
    providerKey: String,
    tagline: String,
    langs: List<String>,
    defaultLang: String,
    primaryCategory: LibraryCategory,
    categories: Set<LibraryCategory>,
  ): ExpansionRestProvider =
    rest(
      client = client,
      id = id,
      name = name,
      endpointUrl = "https://api.osf.io/v2/preprints/",
      kind = ExpansionRestKind.OSF_COMMUNITY,
      tagline = tagline,
      langs = langs,
      formats = listOf(BookFormat.PDF, BookFormat.HTML),
      accessType = SourceAccessType.OPEN_ACCESS,
      status = FULLY_FUNCTIONAL,
      officialUrl = "https://osf.io/preprints/$providerKey",
      primaryCategory = primaryCategory,
      categories = categories,
      defaultLang = defaultLang,
      extraParam = providerKey,
    )

  private fun treePdf(
    client: OkHttpClient,
    id: String,
    name: String,
    owner: String,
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
              functionalityStatus = FULLY_FUNCTIONAL,
              officialUrl = "https://github.com/$owner/$repo",
              adapterType = "GitHubCatalogProvider",
            ),
          owner = owner,
          repo = repo,
          branch = branch,
          authorLabel = owner,
          defaultSubject = subject,
          defaultLanguage = lang,
        ),
    )

  private fun md(
    client: OkHttpClient,
    id: String,
    name: String,
    rawUrl: String,
    officialUrl: String,
    tagline: String,
    subject: String,
    primaryCategory: LibraryCategory,
    categories: Set<LibraryCategory>,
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
              supportedLanguages = listOf("en"),
              supportsIsbn = false,
              requiresAuth = false,
              authNote = "No authentication required (Raw Markdown)",
              primaryCategory = primaryCategory,
              categories = categories + primaryCategory,
              supportedFormats = listOf(BookFormat.PDF, BookFormat.EPUB, BookFormat.HTML),
              accessType = SourceAccessType.OPEN_ACCESS,
              functionalityStatus = FULLY_FUNCTIONAL,
              officialUrl = officialUrl,
              adapterType = "GitHubCatalogProvider",
            ),
          rawMarkdownUrl = rawUrl,
          authorLabel = name,
          defaultSubject = subject,
          defaultLanguage = "en",
        ),
    )

  private fun wiki(
    client: OkHttpClient,
    id: String,
    name: String,
    host: String,
    lang: String,
    projectLabel: String,
    primaryCategory: LibraryCategory,
    categories: Set<LibraryCategory>,
    accessType: SourceAccessType,
    status: SourceFunctionalityStatus,
    formats: List<BookFormat> = listOf(BookFormat.HTML),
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
              tagline = "Public Wikimedia $projectLabel resources ($lang)",
              supportedLanguages = listOf(lang),
              supportsIsbn = false,
              requiresAuth = false,
              authNote = "No authentication required (MediaWiki API)",
              primaryCategory = primaryCategory,
              categories = categories + primaryCategory,
              supportedFormats = formats,
              accessType = accessType,
              functionalityStatus = status,
              officialUrl = "https://$host",
              adapterType = "MediaWikiBookProvider",
            ),
          host = host,
          languageCode = lang,
          projectLabel = projectLabel,
        ),
    )
}
