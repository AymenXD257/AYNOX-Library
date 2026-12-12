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
 * Registers 100 live-verified unique library sources bringing AYNOX-Library from 300 to 400
 * total active sources across Arabic/MENA & Francophone university repositories, open textbooks,
 * GraphQL/REST/Elasticsearch book catalogs, GitHub CS/Mathematics open textbooks, Islamic
 * heritage APIs, global university OAI-PMH archives, and Wikimedia book/text libraries.
 */
internal object VerifiedSources400Catalog {

  fun createExpansion400Providers(client: OkHttpClient): List<BookProvider> =
    restGraphQlOpdsAndOerProviders(client) +
      arabicAndMenaRepositories(client) +
      francophoneBelgianSwissCanadian(client) +
      githubStemAndMathProviders(client) +
      globalUsEuAuNzOai(client) +
      wikimedia400Providers(client)

  // 14 providers: 7 REST/GraphQL/Elastic/Islamic + 1 OPDS Atom + 6 Open Educational & Wikibooks/Wikiversity
  private fun restGraphQlOpdsAndOerProviders(client: OkHttpClient): List<BookProvider> =
    listOf(
      rest(
        client,
        id = "wellcome_collection",
        name = "Wellcome Collection Open Library",
        endpointUrl = "https://api.wellcomecollection.org/catalogue/v2/works",
        kind = ExpansionRestKind.WELLCOME_V2,
        tagline = "Digitized medical history books, manuscripts & illustrations with thumbnails",
        langs = listOf("en", "fr", "ar"),
        formats = listOf(BookFormat.HTML),
        accessType = SourceAccessType.OPEN_ACCESS,
        status = SEARCH_ONLY,
        officialUrl = "https://wellcomecollection.org",
        primaryCategory = HISTORY_HUMANITIES,
        categories = setOf(HISTORY_HUMANITIES, ENGLISH_LIBRARIES, SCIENCE_ENGINEERING, LITERATURE_PUBLIC_DOMAIN),
      ),
      rest(
        client,
        id = "oersi_oer",
        name = "OERSI • Open Educational Resources",
        endpointUrl = "https://oersi.org/api/search/oer_data/_search",
        kind = ExpansionRestKind.OERSI_ELASTIC,
        tagline = "European Open Educational Resources search index (open textbooks & PDFs)",
        langs = listOf("en", "de", "fr"),
        formats = listOf(BookFormat.PDF, BookFormat.EPUB, BookFormat.HTML),
        accessType = SourceAccessType.OPEN_ACCESS,
        status = FULLY_FUNCTIONAL,
        officialUrl = "https://oersi.org",
        primaryCategory = OPEN_TEXTBOOKS,
        categories = setOf(OPEN_TEXTBOOKS, GENERAL_MULTIDISCIPLINARY, SCIENCE_ENGINEERING, CS_PROGRAMMING),
      ),
      rest(
        client,
        id = "thoth_open_books",
        name = "Thoth • Open Access Book Metadata",
        endpointUrl = "https://api.thoth.pub/graphql",
        kind = ExpansionRestKind.THOTH_GRAPHQL,
        tagline = "Open-access scholarly monographs, DOIs, cover art & publisher links",
        langs = listOf("en"),
        formats = listOf(BookFormat.HTML),
        accessType = SourceAccessType.OPEN_ACCESS,
        status = SEARCH_ONLY,
        officialUrl = "https://thoth.pub",
        primaryCategory = ACADEMIC_RESEARCH,
        categories = setOf(ACADEMIC_RESEARCH, ENGLISH_LIBRARIES, HISTORY_HUMANITIES, OPEN_TEXTBOOKS),
      ),
      rest(
        client,
        id = "libris_sweden_xsearch",
        name = "LIBRIS Sweden • National Library",
        endpointUrl = "https://libris.kb.se/xsearch",
        kind = ExpansionRestKind.LIBRIS_XSEARCH,
        tagline = "National Library of Sweden open bibliographic catalog (SV/EN/FR/DE)",
        langs = listOf("sv", "en", "fr", "de"),
        formats = listOf(BookFormat.HTML),
        accessType = SourceAccessType.OPEN_ACCESS,
        status = SEARCH_ONLY,
        officialUrl = "https://libris.kb.se",
        primaryCategory = GENERAL_MULTIDISCIPLINARY,
        categories = setOf(GENERAL_MULTIDISCIPLINARY, HISTORY_HUMANITIES, ACADEMIC_RESEARCH),
        defaultLang = "sv",
      ),
      OpdsPublicProvider(
        client = client,
        config =
          OpdsPublicSourceConfig(
            descriptor =
              ProviderDescriptor(
                id = "ebooksgratuits_opds",
                name = "Ebooks Libres & Gratuits (FR)",
                tier = ProviderTier.FREE,
                tagline = "Public-domain French & world literature EPUB & PDF OPDS catalog",
                supportedLanguages = listOf("fr"),
                supportsIsbn = false,
                requiresAuth = false,
                authNote = "No authentication required (OPDS Atom Feed)",
                primaryCategory = LITERATURE_PUBLIC_DOMAIN,
                categories = setOf(LITERATURE_PUBLIC_DOMAIN, FRENCH_LIBRARIES, HISTORY_HUMANITIES),
                supportedFormats = listOf(BookFormat.EPUB, BookFormat.PDF),
                accessType = SourceAccessType.PUBLIC_DOMAIN,
                functionalityStatus = FULLY_FUNCTIONAL,
                officialUrl = "https://www.ebooksgratuits.com",
                adapterType = "OpdsPublicProvider",
              ),
            baseUrl = "https://www.ebooksgratuits.com/opds/feed.php",
            queryParamName = "",
            defaultLanguage = "fr",
          ),
      ),
      rest(
        client,
        id = "quran_fawaz_editions",
        name = "Quran Translations Index • 90+ Langs",
        endpointUrl = "https://cdn.jsdelivr.net/gh/fawazahmed0/quran-api@1/editions.json",
        kind = ExpansionRestKind.QURAN_FAWAZ_EDITIONS,
        tagline = "400+ open Quran translations & script editions across 90+ languages",
        langs = listOf("ar", "en", "fr", "es", "de", "tr", "fa"),
        formats = listOf(BookFormat.HTML),
        accessType = SourceAccessType.PUBLIC_DOMAIN,
        status = SEARCH_ONLY,
        officialUrl = "https://github.com/fawazahmed0/quran-api",
        primaryCategory = ISLAMIC_HERITAGE,
        categories = setOf(ISLAMIC_HERITAGE, ARABIC_LIBRARIES, ENGLISH_LIBRARIES, FRENCH_LIBRARIES),
        defaultLang = "ar",
      ),
      rest(
        client,
        id = "equran_id_v2",
        name = "EQuran.id v2 • القرآن الكريم",
        endpointUrl = "https://equran.id/api/v2/surat",
        kind = ExpansionRestKind.EQURAN_V2,
        tagline = "Verified 114-surah Arabic Quran metadata & bilingual commentary API v2",
        langs = listOf("ar"),
        formats = listOf(BookFormat.HTML),
        accessType = SourceAccessType.OPEN_ACCESS,
        status = SEARCH_ONLY,
        officialUrl = "https://equran.id",
        primaryCategory = ISLAMIC_HERITAGE,
        categories = setOf(ISLAMIC_HERITAGE, ARABIC_LIBRARIES),
        defaultLang = "ar",
      ),
      rest(
        client,
        id = "hisn_muslim_ar",
        name = "Hisn al-Muslim • حصن المسلم",
        endpointUrl = "https://www.hisnmuslim.com/api/ar/husn_ar.json",
        kind = ExpansionRestKind.HISN_MUSLIM_JSON,
        tagline = "Authentic Arabic Islamic supplications & 132 Adhkar chapters (حصن المسلم)",
        langs = listOf("ar"),
        formats = listOf(BookFormat.HTML),
        accessType = SourceAccessType.FREE,
        status = SEARCH_ONLY,
        officialUrl = "https://www.hisnmuslim.com",
        primaryCategory = ISLAMIC_HERITAGE,
        categories = setOf(ISLAMIC_HERITAGE, ARABIC_LIBRARIES),
        defaultLang = "ar",
      ),
      oai(
        client,
        id = "kennesaw_alg_oai",
        name = "Kennesaw State • Open Textbooks & OER",
        endpointUrl = "https://digitalcommons.kennesaw.edu/do/oai/",
        tagline = "Affordable Learning Georgia & Kennesaw State open textbooks & monographs (PDF)",
        langs = listOf("en"),
        subject = "Open Textbooks",
        defaultLang = "en",
        primaryCategory = OPEN_TEXTBOOKS,
        categories = setOf(OPEN_TEXTBOOKS, MATH_STATS, CS_PROGRAMMING, ENGLISH_LIBRARIES),
        officialUrl = "https://digitalcommons.kennesaw.edu",
        status = FULLY_FUNCTIONAL,
      ),
      wiki(client, "wikibooks_nl", "Wikiboeken (Nederlands)", "nl.wikibooks.org", "nl", "Wikiboeken", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, GENERAL_MULTIDISCIPLINARY), SourceAccessType.OPEN_ACCESS, status = SEARCH_ONLY),
      wiki(client, "wikibooks_uk", "Вікіпідручник (Українська)", "uk.wikibooks.org", "uk", "Вікіпідручник", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, SCIENCE_ENGINEERING), SourceAccessType.OPEN_ACCESS, status = SEARCH_ONLY),
      wiki(client, "wikibooks_ja", "ウィキブックス (日本語)", "ja.wikibooks.org", "ja", "ウィキブックス", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, GENERAL_MULTIDISCIPLINARY), SourceAccessType.OPEN_ACCESS, status = SEARCH_ONLY),
      wiki(client, "wikiversity_pt", "Wikiversidade (Português)", "pt.wikiversity.org", "pt", "Wikiversidade", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, ACADEMIC_RESEARCH), SourceAccessType.OPEN_ACCESS, status = SEARCH_ONLY),
      wiki(client, "wikiversity_it", "Wikiversità (Italiano)", "it.wikiversity.org", "it", "Wikiversità", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, HISTORY_HUMANITIES), SourceAccessType.OPEN_ACCESS, status = SEARCH_ONLY),
    )

  // 17 providers: Algerian, Moroccan & Lebanese Live DSpace 7 & OAI-PMH Repositories
  private fun arabicAndMenaRepositories(client: OkHttpClient): List<BookProvider> =
    listOf(
      dspace7(client, "boumerdes_dz_oai", "Univ. Boumerdès • UMBB DSpace (DZ)", "https://dspace.univ-boumerdes.dz", "M'Hamed Bougara University Boumerdès engineering, oil/gas & CS theses", listOf("fr", "ar", "en"), "Algerian Engineering", "fr", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, ARABIC_LIBRARIES, FRENCH_LIBRARIES, ACADEMIC_RESEARCH)),
      oai(client, "usthb_dz_oai", "USTHB Algiers • DSpace Archive (DZ)", "https://dspace.usthb.dz/server/oai/request", "Université des Sciences et de la Technologie Houari Boumediene STEM theses", listOf("fr", "ar", "en"), "USTHB Science & Tech", "fr", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, MATH_STATS, CS_PROGRAMMING, ARABIC_LIBRARIES, FRENCH_LIBRARIES), "https://dspace.usthb.dz", status = SEARCH_ONLY),
      dspace7(client, "setif1_dz_oai", "Univ. Sétif 1 • Ferhat Abbas Archive", "https://repository.univ-setif.dz", "Université Sétif 1 Ferhat Abbas science, optics, medicine & theses (DZ)", listOf("fr", "ar", "en"), "Sétif Research", "fr", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, ARABIC_LIBRARIES, FRENCH_LIBRARIES, ACADEMIC_RESEARCH)),
      oai(client, "laghouat_dz_oai", "Univ. Laghouat • DSpace Archive (DZ)", "https://dspace.lagh-univ.dz/server/oai/request", "Amar Telidji University of Laghouat Arabic & Francophone theses", listOf("ar", "fr", "en"), "Laghouat Theses", "ar", ARABIC_LIBRARIES, setOf(ARABIC_LIBRARIES, FRENCH_LIBRARIES, ACADEMIC_RESEARCH), "https://dspace.lagh-univ.dz", status = SEARCH_ONLY),
      dspace7(client, "eloued_dz_oai", "Univ. El Oued • Open Archives (DZ)", "https://archives.univ-eloued.dz", "University of El Oued Arabic literature, Islamic studies & science theses", listOf("ar", "fr", "en"), "El Oued Archives", "ar", ARABIC_LIBRARIES, setOf(ARABIC_LIBRARIES, ISLAMIC_HERITAGE, ACADEMIC_RESEARCH)),
      oai(client, "barika_dz_oai", "Univ. Barika • DSpace Archive (DZ)", "https://dspace.cu-barika.dz/server/oai/request", "Centre Universitaire de Barika Arabic law, economics & computing theses", listOf("ar", "fr"), "Barika Theses", "ar", ARABIC_LIBRARIES, setOf(ARABIC_LIBRARIES, FRENCH_LIBRARIES, ACADEMIC_RESEARCH), "https://dspace.cu-barika.dz", status = SEARCH_ONLY),
      oai(client, "oran1_dz_oai", "Univ. Oran 1 • Ahmed Ben Bella (DZ)", "https://apidspace.univ-oran1.dz/server/oai/request", "Université Oran 1 science, Arabic literature & Francophone dissertations", listOf("ar", "fr", "en"), "Oran 1 Research", "ar", ARABIC_LIBRARIES, setOf(ARABIC_LIBRARIES, FRENCH_LIBRARIES, SCIENCE_ENGINEERING, ACADEMIC_RESEARCH), "https://dspace.univ-oran1.dz", status = SEARCH_ONLY),
      oai(client, "annaba_dz_oai", "Univ. Annaba • Badji Mokhtar (DZ)", "https://dspace.univ-annaba.dz/server/oai/request", "Badji Mokhtar University Annaba metallurgy, CS, medicine & Arabic theses", listOf("fr", "ar", "en"), "Annaba Research", "fr", ARABIC_LIBRARIES, setOf(ARABIC_LIBRARIES, FRENCH_LIBRARIES, SCIENCE_ENGINEERING, ACADEMIC_RESEARCH), "https://dspace.univ-annaba.dz", status = SEARCH_ONLY),
      oai(client, "ummto_tizi_oai", "Univ. Tizi Ouzou • UMMTO DSpace (DZ)", "https://dspace.ummto.dz/server/oai/request", "Université Mouloud Mammeri de Tizi-Ouzou engineering, linguistics & theses", listOf("fr", "ar", "en"), "UMMTO Archive", "fr", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, ARABIC_LIBRARIES, SCIENCE_ENGINEERING, ACADEMIC_RESEARCH), "https://dspace.ummto.dz", status = SEARCH_ONLY),
      oai(client, "esi_sba_oai", "ESI Sidi Bel Abbès • CS Repository", "https://repository.esi-sba.dz/oai/request", "École Supérieure en Informatique Sidi Bel Abbès CS, AI & software theses", listOf("fr", "en", "ar"), "Computer Science", "fr", CS_PROGRAMMING, setOf(CS_PROGRAMMING, ARABIC_LIBRARIES, FRENCH_LIBRARIES, ACADEMIC_RESEARCH), "https://repository.esi-sba.dz", status = SEARCH_ONLY),
      dspace7(client, "toubkal_imist_oai", "IMIST Morocco • Toubkal National", "https://toubkal.imist.ma", "Moroccan national doctoral thesis repository (Arabic, French & STEM)", listOf("fr", "ar", "en"), "Maghreb Theses", "fr", ARABIC_LIBRARIES, setOf(ARABIC_LIBRARIES, FRENCH_LIBRARIES, ACADEMIC_RESEARCH)),
      dspace7(
        client,
        "univ_usto_ds7",
        "USTO-MB Oran • DSpace Repository (DZ)",
        "https://dspace.univ-usto.dz",
        "Université des Sciences et de la Technologie d'Oran engineering & physics theses",
        listOf("fr", "ar", "en"),
        "USTO Engineering",
        "fr",
        SCIENCE_ENGINEERING,
        setOf(SCIENCE_ENGINEERING, ARABIC_LIBRARIES, FRENCH_LIBRARIES, ACADEMIC_RESEARCH),
        supportedFormats = listOf(BookFormat.PDF, BookFormat.EPUB, BookFormat.TXT, BookFormat.HTML),
        status = FULLY_FUNCTIONAL,
        resolveBitstreams = true,
      ),
      dspace7(client, "esi_algiers_ds7", "ESI Algiers • Oued Smar Repository (DZ)", "https://dspace.esi.dz", "École nationale Supérieure d'Informatique Algiers CS, AI & security theses", listOf("fr", "en", "ar"), "Computer Science", "fr", CS_PROGRAMMING, setOf(CS_PROGRAMMING, ARABIC_LIBRARIES, FRENCH_LIBRARIES, ACADEMIC_RESEARCH)),
      dspace7(client, "univ_blida2_ds7", "Univ. Blida 2 • Lounici Ali DSpace (DZ)", "https://dspace.univ-blida2.dz", "Université Blida 2 Arabic literature, humanities, law & social science theses", listOf("ar", "fr", "en"), "Blida 2 Humanities", "ar", ARABIC_LIBRARIES, setOf(ARABIC_LIBRARIES, HISTORY_HUMANITIES, FRENCH_LIBRARIES, ACADEMIC_RESEARCH)),
      dspace7(client, "ens_kouba_ds7", "ENS Kouba Algiers • DSpace (DZ)", "https://dspace.ens-kouba.dz", "École Normale Supérieure de Kouba mathematics, physics & Arabic education", listOf("ar", "fr", "en"), "ENS Kouba Education", "ar", ARABIC_LIBRARIES, setOf(ARABIC_LIBRARIES, MATH_STATS, OPEN_TEXTBOOKS, ACADEMIC_RESEARCH)),
      dspace7(client, "mosta_dz_ds7", "Univ. Mostaganem • E-Biblio DSpace (DZ)", "https://e-biblio.univ-mosta.dz", "Abdelhamid Ibn Badis University Mostaganem Arabic, STEM & French theses", listOf("ar", "fr", "en"), "Mostaganem Theses", "ar", ARABIC_LIBRARIES, setOf(ARABIC_LIBRARIES, FRENCH_LIBRARIES, ACADEMIC_RESEARCH)),
      oai(client, "lau_lebanon_oai", "LAU • Lebanese American Univ. (LB)", "https://laur.lau.edu.lb:8443/oai/request", "Lebanese American University Beirut theses, Arab studies & engineering archive", listOf("en", "ar"), "LAU Research", "en", ARABIC_LIBRARIES, setOf(ARABIC_LIBRARIES, ENGLISH_LIBRARIES, ACADEMIC_RESEARCH), "https://laur.lau.edu.lb:8443", status = SEARCH_ONLY),
    )

  // 13 providers: Francophone, Swiss, Belgian & Canadian Universities
  private fun francophoneBelgianSwissCanadian(client: OkHttpClient): List<BookProvider> =
    listOf(
      oai(client, "unige_archive_oai", "Univ. Genève • Archive Ouverte (CH)", "https://archive-ouverte.unige.ch/oai", "Université de Genève open humanities, science, psychology & law records", listOf("fr", "en"), "Geneva Scholarship", "fr", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, HISTORY_HUMANITIES, ACADEMIC_RESEARCH), "https://archive-ouverte.unige.ch", status = SEARCH_ONLY),
      oai(client, "unibe_boris_oai", "Univ. Bern • BORIS Portal (CH)", "https://boris-portal.unibe.ch/server/oai/request", "University of Bern open research publications, physics & humanities", listOf("de", "fr", "en"), "Bern Research", "de", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, SCIENCE_ENGINEERING, HISTORY_HUMANITIES), "https://boris-portal.unibe.ch", status = SEARCH_ONLY),
      oai(client, "uzh_zora_oai", "Univ. Zurich • ZORA Archive (CH)", "https://www.zora.uzh.ch/server/oai/request", "Zurich Open Repository and Archive medicine, humanities & monographs", listOf("de", "en"), "Zurich Research", "de", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, HISTORY_HUMANITIES, SCIENCE_ENGINEERING), "https://www.zora.uzh.ch"),
      oai(client, "cirad_agritrop_oai", "CIRAD • Agritrop (France)", "https://agritrop.cirad.fr/cgi/oai2", "French agricultural, environmental & biological research monographs", listOf("fr", "en"), "Agronomy & Biology", "fr", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, SCIENCE_ENGINEERING, ACADEMIC_RESEARCH), "https://agritrop.cirad.fr"),
      oai(client, "ifremer_archimer_oai", "Ifremer • Archimer (France)", "https://archimer.ifremer.fr/oai/OAIHandler", "French oceanography, marine engineering & Earth science open archive", listOf("fr", "en"), "Marine Science", "fr", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, SCIENCE_ENGINEERING, ACADEMIC_RESEARCH), "https://archimer.ifremer.fr"),
      oai(client, "umons_orbi_oai", "UMONS • ORBi Repository (Belgium)", "https://orbi.umons.ac.be/oai/request", "Université de Mons French engineering, math, psychology & AI publications", listOf("fr", "en"), "Mons Research", "fr", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, SCIENCE_ENGINEERING, MATH_STATS, ACADEMIC_RESEARCH), "https://orbi.umons.ac.be"),
      oai(client, "uqtr_cognitio_oai", "UQTR • Cognitio Archive (Québec)", "https://depot-e.uqtr.ca/cgi/oai2", "Université du Québec à Trois-Rivières engineering & education theses", listOf("fr", "en"), "UQTR Theses", "fr", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, ACADEMIC_RESEARCH, SCIENCE_ENGINEERING), "https://depot-e.uqtr.ca"),
      oai(client, "uqac_constellation_oai", "UQAC • Constellation (Québec)", "https://constellation.uqac.ca/cgi/oai2", "Université du Québec à Chicoutimi French regional studies & computing", listOf("fr", "en"), "UQAC Research", "fr", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, ACADEMIC_RESEARCH, HISTORY_HUMANITIES), "https://constellation.uqac.ca"),
      oai(client, "uqat_deposit_oai", "UQAT • Depositum Archive (Québec)", "https://depositum.uqat.ca/cgi/oai2", "Université du Québec en Abitibi-Témiscamingue Francophone theses & PDFs", listOf("fr", "en"), "UQAT Theses", "fr", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, SCIENCE_ENGINEERING, ACADEMIC_RESEARCH), "https://depositum.uqat.ca"),
      rest(
        client,
        id = "ugent_biblio_oai",
        name = "Ghent Univ. • Biblio Archive (BE)",
        endpointUrl = "https://biblio.ugent.be/publication",
        kind = ExpansionRestKind.UGENT_BIBLIO_JSON,
        tagline = "Ghent University academic bibliography & open-access monograph records",
        langs = listOf("en", "fr", "nl"),
        formats = listOf(BookFormat.PDF, BookFormat.HTML),
        accessType = SourceAccessType.OPEN_ACCESS,
        status = FULLY_FUNCTIONAL,
        officialUrl = "https://biblio.ugent.be",
        primaryCategory = ACADEMIC_RESEARCH,
        categories = setOf(ACADEMIC_RESEARCH, SCIENCE_ENGINEERING, HISTORY_HUMANITIES),
      ),
      oai(client, "kuleuven_lirias_oai", "KU Leuven • Lirias Archive (BE)", "https://lirias.kuleuven.be/oai/request", "KU Leuven open research archive in CS, mathematics & humanities", listOf("en", "fr"), "KU Leuven Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, SCIENCE_ENGINEERING, MATH_STATS), "https://lirias.kuleuven.be", status = SEARCH_ONLY),
      oai(client, "mcgill_scholaris_oai", "McGill Univ. • eScholarship (CA)", "https://mcgill.scholaris.ca/server/oai/request", "McGill University Montreal bilingual EN/FR open theses & research", listOf("en", "fr"), "McGill Theses", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, ENGLISH_LIBRARIES, FRENCH_LIBRARIES), "https://escholarship.mcgill.ca", status = SEARCH_ONLY),
      dspace7(client, "athabasca_dt_oai", "Athabasca Univ. • AUSpace (Canada)", "https://auspace.athabascau.ca", "Athabasca University open distance-education, CS & nursing theses", listOf("en"), "Distance Education", "en", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, ENGLISH_LIBRARIES, ACADEMIC_RESEARCH)),
    )

  // 13 providers: GitHub Open STEM, CS & Mathematics Textbooks
  private fun githubStemAndMathProviders(client: OkHttpClient): List<BookProvider> =
    listOf(
      treePdf(
        client,
        id = "gh_mml_book",
        name = "Mathematics for Machine Learning",
        owner = "mml-book",
        repo = "mml-book.github.io",
        branch = "master",
        tagline = "Deisenroth, Faisal & Ong linear algebra, calculus & probability book (PDF)",
        subject = "Mathematics & ML",
        lang = "en",
        primaryCategory = MATH_STATS,
        categories = setOf(MATH_STATS, CS_PROGRAMMING, OPEN_TEXTBOOKS),
        fallbackEntries =
          listOf(
            DirectBookEntry("Mathematics for Machine Learning (Full Book PDF)", "https://raw.githubusercontent.com/mml-book/mml-book.github.io/master/book/mml-book.pdf", BookFormat.PDF),
            DirectBookEntry("Mathematics for Machine Learning (Printed Edition PDF)", "https://raw.githubusercontent.com/mml-book/mml-book.github.io/master/book/mml-book_printed.pdf", BookFormat.PDF),
          ),
      ),
      releaseBooks(
        client,
        id = "gh_d2l_en",
        name = "Dive into Deep Learning (D2L.ai)",
        owner = "d2l-ai",
        repo = "d2l-en",
        branch = "master",
        authorLabel = "Aston Zhang, Zachary C. Lipton, Mu Li & Alex Smola",
        tagline = "Interactive deep learning textbook with PyTorch, math & release PDFs",
        subject = "Deep Learning",
        primaryCategory = CS_PROGRAMMING,
        categories = setOf(CS_PROGRAMMING, MATH_STATS, OPEN_TEXTBOOKS),
        formats = listOf(BookFormat.PDF, BookFormat.HTML),
        fallbackEntries =
          listOf(
            DirectBookEntry("Dive into Deep Learning (Full Book Release PDF)", "https://github.com/d2l-ai/d2l-en/releases/download/v1.0.3/d2l-en-FULL-1.0.3.pdf", BookFormat.PDF),
            DirectBookEntry("Dive into Deep Learning (arXiv Preprint PDF)", "https://github.com/d2l-ai/d2l-en/releases/download/v1.0.3/d2l-en-arxiv-1.0.3.pdf", BookFormat.PDF),
            DirectBookEntry("Dive into Deep Learning — Interactive Web Edition", "https://d2l.ai/", BookFormat.HTML),
          ),
      ),
      releaseBooks(
        client,
        id = "gh_hott_book",
        name = "Homotopy Type Theory (HoTT Book)",
        owner = "HoTT",
        repo = "book",
        branch = "master",
        authorLabel = "Univalent Foundations Program",
        tagline = "Univalent Foundations of Mathematics collaborative open textbook (PDF)",
        subject = "Type Theory & Logic",
        primaryCategory = MATH_STATS,
        categories = setOf(MATH_STATS, CS_PROGRAMMING, OPEN_TEXTBOOKS),
        formats = listOf(BookFormat.PDF, BookFormat.HTML),
        fallbackEntries =
          listOf(
            DirectBookEntry("Homotopy Type Theory: Univalent Foundations of Mathematics (PDF)", "https://henrychern.wordpress.com/wp-content/uploads/2022/10/hott2.pdf", BookFormat.PDF),
            DirectBookEntry("Homotopy Type Theory Book Official Distributions", "https://homotopytypetheory.org/book/", BookFormat.HTML),
          ),
      ),
      releaseBooks(
        client,
        id = "gh_pro_git",
        name = "Pro Git (2nd Edition Open Book)",
        owner = "progit",
        repo = "progit2",
        branch = "main",
        authorLabel = "Scott Chacon & Ben Straub",
        tagline = "Official Pro Git open-source book PDF & EPUB releases",
        subject = "Version Control & CS",
        primaryCategory = CS_PROGRAMMING,
        categories = setOf(CS_PROGRAMMING, OPEN_TEXTBOOKS, ENGLISH_LIBRARIES),
        formats = listOf(BookFormat.PDF, BookFormat.EPUB, BookFormat.HTML),
        fallbackEntries =
          listOf(
            DirectBookEntry("Pro Git (2nd Edition) — Official Release PDF", "https://github.com/progit/progit2/releases/latest/download/progit.pdf", BookFormat.PDF),
            DirectBookEntry("Pro Git (2nd Edition) — Official Release EPUB", "https://github.com/progit/progit2/releases/latest/download/progit.epub", BookFormat.EPUB),
            DirectBookEntry("Pro Git — Online Book Chapters", "https://git-scm.com/book", BookFormat.HTML),
          ),
      ),
      md(
        client,
        id = "gh_rust_book",
        name = "The Rust Programming Language",
        rawUrl = "https://raw.githubusercontent.com/rust-lang/book/main/src/SUMMARY.md",
        officialUrl = "https://github.com/rust-lang/book",
        tagline = "Official Rust programming textbook covering ownership, systems & safety",
        subject = "Rust & Systems CS",
        primaryCategory = CS_PROGRAMMING,
        categories = setOf(CS_PROGRAMMING, OPEN_TEXTBOOKS, ENGLISH_LIBRARIES),
        webBaseUrl = "https://doc.rust-lang.org/book",
        formats = listOf(BookFormat.HTML),
        status = SEARCH_ONLY,
        fallbackEntries =
          listOf(
            DirectBookEntry("The Rust Programming Language — Full Online Book", "https://doc.rust-lang.org/book/", BookFormat.HTML),
          ),
      ),
      releaseBooks(
        client,
        id = "gh_crafting_interpreters",
        name = "Crafting Interpreters (Nystrom)",
        owner = "munificent",
        repo = "craftinginterpreters",
        branch = "master",
        authorLabel = "Robert Nystrom",
        tagline = "Compilers, bytecode VMs & programming language design open handbook",
        subject = "Compilers",
        primaryCategory = CS_PROGRAMMING,
        categories = setOf(CS_PROGRAMMING, OPEN_TEXTBOOKS, ENGLISH_LIBRARIES),
        formats = listOf(BookFormat.HTML),
        status = SEARCH_ONLY,
        fallbackEntries =
          listOf(
            DirectBookEntry("Crafting Interpreters — Complete Table of Contents", "https://craftinginterpreters.com/contents.html", BookFormat.HTML),
            DirectBookEntry("Crafting Interpreters — Part I: Welcome & Introduction", "https://craftinginterpreters.com/introduction.html", BookFormat.HTML),
            DirectBookEntry("Crafting Interpreters — Part II: A Tree-Walk Interpreter (jlox)", "https://craftinginterpreters.com/a-tree-walk-interpreter.html", BookFormat.HTML),
            DirectBookEntry("Crafting Interpreters — Part III: A Bytecode Virtual Machine (clox)", "https://craftinginterpreters.com/a-bytecode-virtual-machine.html", BookFormat.HTML),
          ),
      ),
      releaseBooks(
        client,
        id = "gh_open_data_structures",
        name = "Open Data Structures (Pat Morin)",
        owner = "patmorin",
        repo = "ods",
        branch = "master",
        authorLabel = "Pat Morin",
        tagline = "University textbook on trees, heaps, hashing & graphs (Python/Java/C++ PDFs)",
        subject = "Data Structures",
        primaryCategory = CS_PROGRAMMING,
        categories = setOf(CS_PROGRAMMING, MATH_STATS, OPEN_TEXTBOOKS),
        formats = listOf(BookFormat.PDF, BookFormat.HTML),
        fallbackEntries =
          listOf(
            DirectBookEntry("Open Data Structures (in Python) — Official PDF", "https://opendatastructures.org/ods-python.pdf", BookFormat.PDF),
            DirectBookEntry("Open Data Structures (in Java) — Official PDF", "https://opendatastructures.org/ods-java.pdf", BookFormat.PDF),
            DirectBookEntry("Open Data Structures (in C++) — Official PDF", "https://opendatastructures.org/ods-cpp.pdf", BookFormat.PDF),
            DirectBookEntry("Open Data Structures — Book Portal", "https://opendatastructures.org/", BookFormat.HTML),
          ),
      ),
      treePdf(
        client,
        id = "gh_book_of_proof",
        name = "Book of Proof (Richard Hammack)",
        owner = "RichardHammack",
        repo = "RichardHammack.github.io",
        branch = "master",
        tagline = "Richard Hammack open undergraduate textbook on mathematical proofs (PDF)",
        subject = "Mathematical Proofs",
        lang = "en",
        primaryCategory = MATH_STATS,
        categories = setOf(MATH_STATS, OPEN_TEXTBOOKS, ENGLISH_LIBRARIES),
        fallbackEntries =
          listOf(
            DirectBookEntry(
              title = "Book of Proof (3rd Edition) — Complete Textbook PDF",
              url = "https://richardhammack.github.io/BookOfProof/Main.pdf",
              format = BookFormat.PDF,
              coverUrl = "https://raw.githubusercontent.com/RichardHammack/RichardHammack.github.io/master/BookOfProof/Cover3BlueFront400.jpg",
            ),
          ),
      ),
      releaseBooks(
        client,
        id = "gh_ctfp_pdf",
        name = "Category Theory for Programmers (PDF)",
        owner = "hmemcpy",
        repo = "milewski-ctfp-pdf",
        branch = "master",
        authorLabel = "Bartosz Milewski",
        tagline = "Bartosz Milewski Category Theory for Programmers compiled PDF releases",
        subject = "Category Theory",
        primaryCategory = MATH_STATS,
        categories = setOf(MATH_STATS, CS_PROGRAMMING, OPEN_TEXTBOOKS),
        formats = listOf(BookFormat.PDF),
        fallbackEntries =
          listOf(
            DirectBookEntry("Category Theory for Programmers (Haskell PDF, v1.3.0)", "https://github.com/hmemcpy/milewski-ctfp-pdf/releases/download/v1.3.0/category-theory-for-programmers.pdf", BookFormat.PDF),
            DirectBookEntry("Category Theory for Programmers (Scala PDF, v1.3.0)", "https://github.com/hmemcpy/milewski-ctfp-pdf/releases/download/v1.3.0/category-theory-for-programmers-scala.pdf", BookFormat.PDF),
          ),
      ),
      releaseBooks(
        client,
        id = "gh_eloquent_js",
        name = "Eloquent JavaScript (4th Ed.)",
        owner = "marijnh",
        repo = "Eloquent-JavaScript",
        branch = "main",
        authorLabel = "Marijn Haverbeke",
        tagline = "Modern introduction to JavaScript & web programming (PDF & web chapters)",
        subject = "Programming",
        primaryCategory = CS_PROGRAMMING,
        categories = setOf(CS_PROGRAMMING, OPEN_TEXTBOOKS, ENGLISH_LIBRARIES),
        formats = listOf(BookFormat.PDF, BookFormat.EPUB, BookFormat.HTML),
        fallbackEntries =
          listOf(
            DirectBookEntry("Eloquent JavaScript (4th Edition) — Full Book PDF", "https://eloquentjavascript.net/Eloquent_JavaScript.pdf", BookFormat.PDF),
            DirectBookEntry("Eloquent JavaScript — Interactive Web Book", "https://eloquentjavascript.net/", BookFormat.HTML),
          ),
      ),
      treePdf(
        client,
        id = "gh_jeff_algorithms",
        name = "Algorithms (Jeff Erickson)",
        owner = "jeffgerickson",
        repo = "algorithms",
        branch = "master",
        tagline = "UIUC Prof. Jeff Erickson classic textbook on algorithms & complexity (PDF)",
        subject = "Algorithms",
        lang = "en",
        primaryCategory = CS_PROGRAMMING,
        categories = setOf(CS_PROGRAMMING, MATH_STATS, OPEN_TEXTBOOKS),
        fallbackEntries =
          listOf(
            DirectBookEntry("Algorithms by Jeff Erickson (Complete Book PDF)", "https://raw.githubusercontent.com/jeffgerickson/algorithms/master/0th%20edition/Algorithms-JeffE.pdf", BookFormat.PDF),
          ),
      ),
      releaseBooks(
        client,
        id = "gh_modsimpy",
        name = "Modeling & Simulation in Python",
        owner = "AllenDowney",
        repo = "ModSimPy",
        branch = "master",
        authorLabel = "Allen B. Downey",
        tagline = "Physical & computational modeling textbook in Python (open HTML chapters)",
        subject = "Computational Physics",
        primaryCategory = SCIENCE_ENGINEERING,
        categories = setOf(SCIENCE_ENGINEERING, MATH_STATS, CS_PROGRAMMING, OPEN_TEXTBOOKS),
        formats = listOf(BookFormat.HTML),
        status = SEARCH_ONLY,
        fallbackEntries =
          listOf(
            DirectBookEntry("Modeling and Simulation in Python — Book Index", "https://allendowney.github.io/ModSimPy/", BookFormat.HTML),
            DirectBookEntry("ModSimPy Chapter 1: Modeling", "https://allendowney.github.io/ModSimPy/chap01.html", BookFormat.HTML),
            DirectBookEntry("ModSimPy Chapter 2: Modeling Systems", "https://allendowney.github.io/ModSimPy/chap02.html", BookFormat.HTML),
            DirectBookEntry("ModSimPy Chapter 11: Case Studies & Epidemiology", "https://allendowney.github.io/ModSimPy/chap11.html", BookFormat.HTML),
          ),
      ),
      treePdf(
        client,
        id = "gh_cphb_book",
        name = "Competitive Programmer's Handbook",
        owner = "pllk",
        repo = "cphb",
        branch = "master",
        tagline = "Antti Laaksonen open competitive programming, algorithms & graph theory PDF",
        subject = "Algorithms & Competitive CS",
        lang = "en",
        primaryCategory = CS_PROGRAMMING,
        categories = setOf(CS_PROGRAMMING, MATH_STATS, OPEN_TEXTBOOKS),
        fallbackEntries =
          listOf(
            DirectBookEntry("Competitive Programmer's Handbook (Antti Laaksonen PDF)", "https://raw.githubusercontent.com/pllk/cphb/master/book.pdf", BookFormat.PDF),
            DirectBookEntry("Competitive Programmer's Handbook — CSES Mirror PDF", "https://cses.fi/book/book.pdf", BookFormat.PDF),
          ),
      ),
    )

  // 35 providers: Global US/UK/EU/AU/NZ Live Verified OAI-PMH Repositories
  private fun globalUsEuAuNzOai(client: OkHttpClient): List<BookProvider> =
    listOf(
      oai(client, "caltech_authors_oai", "CaltechAUTHORS • Open Archive", "https://authors.library.caltech.edu/oai2d", "California Institute of Technology physics, math, CS & engineering archive", listOf("en"), "Caltech STEM", "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, MATH_STATS, CS_PROGRAMMING, ENGLISH_LIBRARIES), "https://authors.library.caltech.edu", status = SEARCH_ONLY),
      oai(client, "cornell_ecommons_oai", "Cornell Univ. • eCommons Archive", "https://ecommons.cornell.edu/server/oai/request", "Cornell University open monographs, engineering & humanities research", listOf("en"), "Cornell Scholarship", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, ENGLISH_LIBRARIES, SCIENCE_ENGINEERING), "https://ecommons.cornell.edu"),
      oai(client, "vt_vtechworks_oai", "Virginia Tech • VTechWorks", "https://vtechworks.lib.vt.edu/oai/request", "Virginia Tech open engineering, open textbooks & computing theses", listOf("en"), "Virginia Tech STEM", "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, CS_PROGRAMMING, ACADEMIC_RESEARCH), "https://vtechworks.lib.vt.edu"),
      oai(client, "aalto_doc_oai", "Aalto Univ. • Aaltodoc (Finland)", "https://aaltodoc.aalto.fi/server/oai/request", "Aalto University engineering, design, CS & mathematics theses", listOf("en"), "Aalto Engineering", "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, CS_PROGRAMMING, ACADEMIC_RESEARCH), "https://aaltodoc.aalto.fi"),
      oai(client, "open_univ_oro_oai", "The Open Univ. • ORO Archive (UK)", "https://oro.open.ac.uk/cgi/oai2", "UK Open University educational technology, math, science & humanities", listOf("en"), "Open Education", "en", ENGLISH_LIBRARIES, setOf(ENGLISH_LIBRARIES, OPEN_TEXTBOOKS, ACADEMIC_RESEARCH), "https://oro.open.ac.uk"),
      oai(client, "anu_open_oai", "ANU • Open Research (Australia)", "https://openresearch-repository.anu.edu.au/server/oai/request", "Australian National University Press open monographs & dissertations", listOf("en"), "ANU Open Books", "en", ENGLISH_LIBRARIES, setOf(ENGLISH_LIBRARIES, ACADEMIC_RESEARCH, HISTORY_HUMANITIES), "https://openresearch-repository.anu.edu.au"),
      oai(client, "ualberta_era_oai", "Univ. Alberta • ERA Archive (CA)", "https://era.library.ualberta.ca/oai", "University of Alberta open reinforcement learning, CS & science works", listOf("en"), "Alberta Research", "en", ENGLISH_LIBRARIES, setOf(ENGLISH_LIBRARIES, ACADEMIC_RESEARCH, SCIENCE_ENGINEERING), "https://era.library.ualberta.ca", status = SEARCH_ONLY),
      oai(client, "tamu_oaktrust_oai", "Texas A&M • OAKTrust Archive", "https://oaktrust.library.tamu.edu/server/oai/request", "Texas A&M University open books, aerospace & agriculture theses", listOf("en"), "TAMU Scholarship", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, SCIENCE_ENGINEERING, ENGLISH_LIBRARIES), "https://oaktrust.library.tamu.edu", status = SEARCH_ONLY),
      oai(client, "galileo_oer_oai", "GALILEO Open Learning Materials", "https://oer.galileo.usg.edu/do/oai/", "University System of Georgia Affordable Learning open textbooks (PDF)", listOf("en"), "Georgia OER Textbooks", "en", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, MATH_STATS, ENGLISH_LIBRARIES), "https://oer.galileo.usg.edu"),
      oai(client, "odu_digitalcommons_oai", "Old Dominion • ODU DigitalCommons", "https://digitalcommons.odu.edu/do/oai/", "Old Dominion University modeling, engineering, oceanography & CS PDFs", listOf("en"), "ODU Research", "en", ENGLISH_LIBRARIES, setOf(ENGLISH_LIBRARIES, SCIENCE_ENGINEERING, ACADEMIC_RESEARCH), "https://digitalcommons.odu.edu"),
      oai(client, "canterbury_uc_oai", "Univ. Canterbury • UC Research (NZ)", "https://ir.canterbury.ac.nz/server/oai/request", "University of Canterbury New Zealand engineering, math & humanities", listOf("en"), "Canterbury Research", "en", ENGLISH_LIBRARIES, setOf(ENGLISH_LIBRARIES, SCIENCE_ENGINEERING, ACADEMIC_RESEARCH), "https://ir.canterbury.ac.nz", status = SEARCH_ONLY),
      oai(client, "ewu_dc_oai", "Eastern Washington • EWU Digital Commons", "https://dc.ewu.edu/do/oai/", "Eastern Washington University open theses, STEM & education PDFs", listOf("en"), "EWU Scholarship", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, ENGLISH_LIBRARIES, OPEN_TEXTBOOKS), "https://dc.ewu.edu"),
      oai(client, "loyola_ecommons_oai", "Loyola Chicago • eCommons Archive", "https://ecommons.luc.edu/do/oai/", "Loyola University Chicago open humanities, philosophy & law PDFs", listOf("en"), "Loyola Humanities", "en", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, ENGLISH_LIBRARIES, ACADEMIC_RESEARCH), "https://ecommons.luc.edu"),
      oai(client, "niu_huskie_oai", "NIU • Huskie Commons Repository", "https://huskiecommons.lib.niu.edu/do/oai/", "Northern Illinois University open dissertations, math & CS PDFs", listOf("en"), "NIU Scholarship", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, MATH_STATS, ENGLISH_LIBRARIES), "https://huskiecommons.lib.niu.edu"),
      oai(client, "wmich_sw_oai", "Western Michigan • ScholarWorks", "https://scholarworks.wmich.edu/do/oai/", "Western Michigan University open theses, math education & engineering PDFs", listOf("en"), "WMU Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, OPEN_TEXTBOOKS, SCIENCE_ENGINEERING), "https://scholarworks.wmich.edu"),
      oai(client, "utrgv_sw_oai", "UTRGV • ScholarWorks Archive", "https://scholarworks.utrgv.edu/do/oai/", "University of Texas Rio Grande Valley science, physics & bilingual PDFs", listOf("en", "es"), "UTRGV STEM", "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, ACADEMIC_RESEARCH, MATH_STATS), "https://scholarworks.utrgv.edu"),
      oai(client, "colby_dc_oai", "Colby College • Digital Commons", "https://digitalcommons.colby.edu/do/oai/", "Colby College liberal arts, environmental science & literature honors PDFs", listOf("en"), "Colby Scholarship", "en", ENGLISH_LIBRARIES, setOf(ENGLISH_LIBRARIES, HISTORY_HUMANITIES, LITERATURE_PUBLIC_DOMAIN), "https://digitalcommons.colby.edu"),
      oai(client, "und_commons_oai", "Univ. North Dakota • UND Commons", "https://commons.und.edu/do/oai/", "University of North Dakota aerospace, energy & open textbooks PDFs", listOf("en"), "UND Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, SCIENCE_ENGINEERING, OPEN_TEXTBOOKS), "https://commons.und.edu"),
      oai(client, "georgiasouthern_dc_oai", "Georgia Southern • Digital Commons", "https://digitalcommons.georgiasouthern.edu/do/oai/", "Georgia Southern University open dissertations, STEM & humanities PDFs", listOf("en"), "GSU Scholarship", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, SCIENCE_ENGINEERING, ENGLISH_LIBRARIES), "https://digitalcommons.georgiasouthern.edu"),
      oai(client, "sdstate_openprairie_oai", "South Dakota State • Open PRAIRIE", "https://openprairie.sdstate.edu/do/oai/", "South Dakota State University agriculture, engineering & statistics PDFs", listOf("en"), "Open PRAIRIE STEM", "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, MATH_STATS, ACADEMIC_RESEARCH), "https://openprairie.sdstate.edu"),
      oai(client, "rowan_rdw_oai", "Rowan Univ. • Rowan Digital Works", "https://rdw.rowan.edu/do/oai/", "Rowan University engineering, CS, medicine & education open PDFs", listOf("en"), "Rowan Digital Works", "en", ENGLISH_LIBRARIES, setOf(ENGLISH_LIBRARIES, SCIENCE_ENGINEERING, ACADEMIC_RESEARCH), "https://rdw.rowan.edu"),
      oai(client, "trinity_dc_oai", "Trinity Univ. • Digital Commons", "https://digitalcommons.trinity.edu/do/oai/", "Trinity University humanities, classics, economics & CS honors PDFs", listOf("en"), "Trinity Humanities", "en", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, ENGLISH_LIBRARIES, CS_PROGRAMMING), "https://digitalcommons.trinity.edu"),
      oai(client, "bridgew_vc_oai", "Bridgewater State • Virtual Commons", "https://vc.bridgew.edu/do/oai/", "Bridgewater State University open education, literature & history PDFs", listOf("en"), "Bridgewater Commons", "en", ENGLISH_LIBRARIES, setOf(ENGLISH_LIBRARIES, OPEN_TEXTBOOKS, HISTORY_HUMANITIES), "https://vc.bridgew.edu"),
      oai(client, "uno_sw_oai", "Univ. New Orleans • ScholarWorks", "https://scholarworks.uno.edu/do/oai/", "University of New Orleans engineering, urban studies & humanities PDFs", listOf("en"), "UNO Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, HISTORY_HUMANITIES, SCIENCE_ENGINEERING), "https://scholarworks.uno.edu"),
      oai(client, "pacific_sc_oai", "Univ. of the Pacific • Scholarly Commons", "https://scholarlycommons.pacific.edu/do/oai/", "University of the Pacific open theses, pharmacy, law & humanities PDFs", listOf("en"), "Pacific Scholarship", "en", ENGLISH_LIBRARIES, setOf(ENGLISH_LIBRARIES, ACADEMIC_RESEARCH, HISTORY_HUMANITIES), "https://scholarlycommons.pacific.edu"),
      oai(client, "utc_scholar_oai", "UT Chattanooga • UTC Scholar", "https://scholar.utc.edu/do/oai/", "University of Tennessee at Chattanooga engineering, CS & education PDFs", listOf("en"), "UTC Scholar", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, CS_PROGRAMMING, SCIENCE_ENGINEERING), "https://scholar.utc.edu"),
      oai(client, "scu_scholarcommons_oai", "Santa Clara Univ. • Scholar Commons", "https://scholarcommons.scu.edu/do/oai/", "Santa Clara University Silicon Valley CS, robotics, ethics & law PDFs", listOf("en"), "SCU Computing & Ethics", "en", CS_PROGRAMMING, setOf(CS_PROGRAMMING, SCIENCE_ENGINEERING, HISTORY_HUMANITIES), "https://scholarcommons.scu.edu"),
      oai(client, "valpo_dc_oai", "Valparaiso Univ. • ValpoScholar", "https://scholar.valpo.edu/do/oai/", "Valparaiso University open law, theology, humanities & engineering PDFs", listOf("en"), "ValpoScholar", "en", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, ENGLISH_LIBRARIES, ACADEMIC_RESEARCH), "https://scholar.valpo.edu"),
      oai(client, "unh_scholars_oai", "Univ. New Hampshire • Scholars Repository", "https://scholars.unh.edu/do/oai/", "UNH open marine science, physics, Earth systems & engineering PDFs", listOf("en"), "UNH STEM", "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, ACADEMIC_RESEARCH, MATH_STATS), "https://scholars.unh.edu"),
      oai(client, "erau_commons_oai", "Embry-Riddle • Scholarly Commons", "https://commons.erau.edu/do/oai/", "Embry-Riddle Aeronautical University aerospace, aviation & computing PDFs", listOf("en"), "Aerospace Engineering", "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, CS_PROGRAMMING, ACADEMIC_RESEARCH), "https://commons.erau.edu"),
      oai(client, "memphis_dc_oai", "Univ. Memphis • Digital Commons", "https://digitalcommons.memphis.edu/do/oai/", "University of Memphis open dissertations in cognitive science, history & law", listOf("en"), "Memphis Research", "en", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, ACADEMIC_RESEARCH, ENGLISH_LIBRARIES), "https://digitalcommons.memphis.edu"),
      oai(client, "spu_dc_oai", "Seattle Pacific • Digital Commons", "https://digitalcommons.spu.edu/do/oai/", "Seattle Pacific University theology, psychology, literature & STEM PDFs", listOf("en"), "SPU Scholarship", "en", ENGLISH_LIBRARIES, setOf(ENGLISH_LIBRARIES, HISTORY_HUMANITIES, ACADEMIC_RESEARCH), "https://digitalcommons.spu.edu"),
      oai(client, "uark_sw_oai", "Univ. Arkansas • ScholarWorks@UARK", "https://scholarworks.uark.edu/do/oai/", "University of Arkansas open monographs, agriculture, engineering & CS PDFs", listOf("en"), "UARK Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, SCIENCE_ENGINEERING, OPEN_TEXTBOOKS), "https://scholarworks.uark.edu"),
      oai(client, "liberty_dc_oai", "Liberty Univ. • Scholars Crossing", "https://digitalcommons.liberty.edu/do/oai/", "Liberty University open history, education, humanities & law PDFs", listOf("en"), "Scholars Crossing", "en", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, ENGLISH_LIBRARIES, ACADEMIC_RESEARCH), "https://digitalcommons.liberty.edu"),
      oai(client, "strathclyde_oai", "Univ. Strathclyde • Strathprints (UK)", "https://strathprints.strath.ac.uk/cgi/oai2", "University of Strathclyde Glasgow photonics, engineering, CS & physics PDFs", listOf("en"), "Strathclyde STEM", "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, CS_PROGRAMMING, MATH_STATS, ACADEMIC_RESEARCH), "https://strathprints.strath.ac.uk"),
    )

  // 8 providers: Multilingual Wikisource & Wikiversity Open Knowledge Projects
  private fun wikimedia400Providers(client: OkHttpClient): List<BookProvider> =
    listOf(
      wiki(client, "wikisource_ja", "ウィキソース (日本語)", "ja.wikisource.org", "ja", "ウィキソース", LITERATURE_PUBLIC_DOMAIN, setOf(LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES), SourceAccessType.PUBLIC_DOMAIN, formats = listOf(BookFormat.EPUB, BookFormat.HTML)),
      wiki(client, "wikisource_ko", "위키문헌 (한국어)", "ko.wikisource.org", "ko", "위키문헌", LITERATURE_PUBLIC_DOMAIN, setOf(LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES), SourceAccessType.PUBLIC_DOMAIN, formats = listOf(BookFormat.EPUB, BookFormat.HTML)),
      wiki(client, "wikisource_nl", "Wikisource (Nederlands)", "nl.wikisource.org", "nl", "Wikisource", LITERATURE_PUBLIC_DOMAIN, setOf(LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES), SourceAccessType.PUBLIC_DOMAIN, formats = listOf(BookFormat.EPUB, BookFormat.HTML)),
      wiki(client, "wikisource_sv", "Wikisource (Svenska)", "sv.wikisource.org", "sv", "Wikisource", LITERATURE_PUBLIC_DOMAIN, setOf(LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES), SourceAccessType.PUBLIC_DOMAIN, formats = listOf(BookFormat.EPUB, BookFormat.HTML)),
      wiki(client, "wikisource_uk", "Вікіджерела (Українська)", "uk.wikisource.org", "uk", "Вікіджерела", LITERATURE_PUBLIC_DOMAIN, setOf(LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES), SourceAccessType.PUBLIC_DOMAIN, formats = listOf(BookFormat.EPUB, BookFormat.HTML)),
      wiki(client, "wikisource_la", "Vicifons (Latina)", "la.wikisource.org", "la", "Vicifons", LITERATURE_PUBLIC_DOMAIN, setOf(LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES), SourceAccessType.PUBLIC_DOMAIN, formats = listOf(BookFormat.EPUB, BookFormat.HTML)),
      wiki(client, "wikisource_ca", "Viquitexts (Català)", "ca.wikisource.org", "ca", "Viquitexts", LITERATURE_PUBLIC_DOMAIN, setOf(LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES), SourceAccessType.PUBLIC_DOMAIN, formats = listOf(BookFormat.EPUB, BookFormat.HTML)),
      wiki(client, "wikiversity_ru", "Викиверситет (Русский)", "ru.wikiversity.org", "ru", "Викиверситет", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, MATH_STATS, SCIENCE_ENGINEERING), SourceAccessType.OPEN_ACCESS, status = SEARCH_ONLY),
    )

  private fun oai(
    client: OkHttpClient,
    id: String,
    name: String,
    endpointUrl: String,
    tagline: String,
    langs: List<String>,
    subject: String,
    defaultLang: String,
    primaryCategory: LibraryCategory,
    categories: Set<LibraryCategory>,
    officialUrl: String,
    status: SourceFunctionalityStatus = FULLY_FUNCTIONAL,
  ): OaiPmhProvider =
    OaiPmhProvider(
      client = client,
      config =
        OaiPmhSourceConfig(
          descriptor =
            ProviderDescriptor(
              id = id,
              name = name,
              tier = ProviderTier.FREE,
              tagline = tagline,
              supportedLanguages = langs,
              supportsIsbn = false,
              requiresAuth = false,
              authNote = "No authentication required (OAI-PMH 2.0)",
              primaryCategory = primaryCategory,
              categories = categories + primaryCategory,
              supportedFormats =
                if (status == FULLY_FUNCTIONAL) listOf(BookFormat.PDF, BookFormat.HTML)
                else listOf(BookFormat.HTML),
              accessType = SourceAccessType.OPEN_ACCESS,
              functionalityStatus = status,
              officialUrl = officialUrl,
              adapterType = "OaiPmhProvider",
            ),
          endpointUrl = endpointUrl,
          defaultSubject = subject,
          defaultLanguage = defaultLang,
        ),
    )

  private fun dspace7(
    client: OkHttpClient,
    id: String,
    name: String,
    baseHostUrl: String,
    tagline: String,
    langs: List<String>,
    subject: String,
    defaultLang: String,
    primaryCategory: LibraryCategory,
    categories: Set<LibraryCategory>,
    supportedFormats: List<BookFormat> = listOf(BookFormat.HTML),
    status: SourceFunctionalityStatus = SEARCH_ONLY,
    resolveBitstreams: Boolean = false,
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
              supportedFormats = supportedFormats,
              accessType = SourceAccessType.OPEN_ACCESS,
              functionalityStatus = status,
              officialUrl = baseHostUrl,
              adapterType = "ExpansionRestProvider",
            ),
          kind = ExpansionRestKind.DSPACE7_SEARCH,
          endpointUrl = baseHostUrl,
          defaultSubject = subject,
          defaultLanguage = defaultLang,
          resolveDspace7Bitstreams = resolveBitstreams,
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
        ),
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
    fallbackEntries: List<DirectBookEntry> = emptyList(),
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
          fallbackEntries = fallbackEntries,
        ),
    )

  private fun releaseBooks(
    client: OkHttpClient,
    id: String,
    name: String,
    owner: String,
    repo: String,
    branch: String,
    authorLabel: String,
    tagline: String,
    subject: String,
    primaryCategory: LibraryCategory,
    categories: Set<LibraryCategory>,
    formats: List<BookFormat>,
    fallbackEntries: List<DirectBookEntry>,
    status: SourceFunctionalityStatus = FULLY_FUNCTIONAL,
  ): GitHubCatalogProvider =
    GitHubCatalogProvider(
      client = client,
      config =
        GitHubCatalogSourceConfig.GitHubReleaseAndBooks(
          descriptor =
            ProviderDescriptor(
              id = id,
              name = name,
              tier = ProviderTier.FREE,
              tagline = tagline,
              supportedLanguages = listOf("en"),
              supportsIsbn = false,
              requiresAuth = false,
              authNote = "No authentication required (GitHub Releases & Direct Book Index)",
              primaryCategory = primaryCategory,
              categories = categories + primaryCategory,
              supportedFormats = formats,
              accessType = SourceAccessType.OPEN_ACCESS,
              functionalityStatus = status,
              officialUrl = "https://github.com/$owner/$repo",
              adapterType = "GitHubCatalogProvider",
            ),
          owner = owner,
          repo = repo,
          branch = branch,
          authorLabel = authorLabel,
          defaultSubject = subject,
          defaultLanguage = "en",
          fallbackEntries = fallbackEntries,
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
    webBaseUrl: String? = null,
    formats: List<BookFormat> = listOf(BookFormat.PDF, BookFormat.EPUB, BookFormat.HTML),
    fallbackEntries: List<DirectBookEntry> = emptyList(),
    status: SourceFunctionalityStatus = FULLY_FUNCTIONAL,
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
              supportedFormats = formats,
              accessType = SourceAccessType.OPEN_ACCESS,
              functionalityStatus = status,
              officialUrl = officialUrl,
              adapterType = "GitHubCatalogProvider",
            ),
          rawMarkdownUrl = rawUrl,
          authorLabel = name,
          defaultSubject = subject,
          defaultLanguage = "en",
          webBaseUrl = webBaseUrl,
          fallbackEntries = fallbackEntries,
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
    status: SourceFunctionalityStatus = FULLY_FUNCTIONAL,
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
