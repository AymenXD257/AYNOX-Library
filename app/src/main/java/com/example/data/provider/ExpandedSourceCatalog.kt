package com.example.data.provider

import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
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
import com.example.core.model.SearchQuery
import com.example.core.model.SourceAccessType
import com.example.core.model.SourceFunctionalityStatus
import okhttp3.OkHttpClient

/**
 * Helper wrapper so core singleton providers carry complete category, access-type,
 * functionality-status, and official-URL taxonomy inside VerifiedSourceRegistry.
 */
internal class DescribedBookProvider(
  private val delegate: BookProvider,
  override val descriptor: ProviderDescriptor,
) : BookProvider {
  override suspend fun search(query: SearchQuery) = delegate.search(query)

  override suspend fun resolveDownloadOption(
    book: BookItem,
    option: BookDownloadOption,
  ): BookDownloadOption = delegate.resolveDownloadOption(book, option)
}

enum class SourcePreset(val id: String) {
  MATHEMATICS("mathematics"),
  PROGRAMMING("programming"),
  ARABIC("arabic"),
  FRENCH("french"),
  ENGLISH("english"),
  ACADEMIC_RESEARCH("academic_research"),
}

internal object ExpandedSourceCatalog {

  fun enrichCoreProvider(
    delegate: BookProvider,
    primaryCategory: LibraryCategory,
    categories: Set<LibraryCategory>,
    supportedFormats: List<BookFormat>,
    accessType: SourceAccessType,
    functionalityStatus: SourceFunctionalityStatus,
    officialUrl: String,
    adapterType: String,
  ): BookProvider =
    DescribedBookProvider(
      delegate = delegate,
      descriptor =
        delegate.descriptor.copy(
          primaryCategory = primaryCategory,
          categories = categories + primaryCategory,
          supportedFormats = supportedFormats,
          accessType = accessType,
          functionalityStatus = functionalityStatus,
          officialUrl = officialUrl,
          adapterType = adapterType,
        ),
    )

  fun createOaiAndRestProviders(client: OkHttpClient): List<BookProvider> {
    val oaiProviders =
      listOf(
        oai(client, "oapen_oai", "OAPEN Open Access Books", "https://library.oapen.org/oai/request", "Peer-reviewed open access academic books (OAI-PMH)", listOf("en", "fr", "de"), "Academic Books", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, GENERAL_MULTIDISCIPLINARY, HISTORY_HUMANITIES), "https://library.oapen.org"),
        oai(client, "doab_oai", "DOAB Directory of Open Books", "https://directory.doabooks.org/oai/request", "Directory of Open Access Books peer-reviewed monographs", listOf("en", "fr", "de", "es"), "Open Monographs", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, GENERAL_MULTIDISCIPLINARY, OPEN_TEXTBOOKS), "https://www.doabooks.org"),
        oai(client, "persee_oai", "Persée Scientific Library", "https://oai.persee.fr/oai", "French scientific & humanities digital archive", listOf("fr", "en"), "French Scholarship", "fr", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, HISTORY_HUMANITIES, ACADEMIC_RESEARCH), "https://www.persee.fr"),
        oai(client, "erudit_oai", "Érudit Francophone Archive", "https://oai.erudit.org/oai/request", "Francophone open humanities & social science monographs", listOf("fr", "en"), "Humanities", "fr", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, HISTORY_HUMANITIES, ACADEMIC_RESEARCH), "https://www.erudit.org"),
        oai(client, "openedition_oai", "OpenEdition Books Archive", "https://oai.openedition.org/", "Open humanities & social science book collections", listOf("fr", "en", "es"), "OpenEdition", "fr", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, FRENCH_LIBRARIES, ACADEMIC_RESEARCH), "https://books.openedition.org"),
        oai(client, "philarchive_oai", "PhilArchive Philosophy", "https://philarchive.org/oai.pl", "Open access philosophy books and treatises", listOf("en", "fr"), "Philosophy", "en", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, ACADEMIC_RESEARCH, ENGLISH_LIBRARIES), "https://philarchive.org"),
        oai(client, "un_digitallib_oai", "UN Digital Library", "https://digitallibrary.un.org/oai2d", "United Nations public reports, treaties, and publications", listOf("en", "fr", "ar", "es"), "Global Affairs", "en", GENERAL_MULTIDISCIPLINARY, setOf(GENERAL_MULTIDISCIPLINARY, HISTORY_HUMANITIES, ARABIC_LIBRARIES, FRENCH_LIBRARIES), "https://digitallibrary.un.org"),
        oai(client, "numdam_oai", "Numdam • Digital Mathematics", "https://www.numdam.org/oai", "France's digital mathematics library of books, seminars & journals", listOf("fr", "en"), "Mathematics", "fr", MATH_STATS, setOf(MATH_STATS, FRENCH_LIBRARIES, ACADEMIC_RESEARCH), "https://www.numdam.org", formats = listOf(BookFormat.PDF, BookFormat.HTML), status = SourceFunctionalityStatus.FULLY_FUNCTIONAL, authNote = "No authentication required (OAI-PMH 2.0 + Direct PDF)"),
        oai(client, "cern_cds_oai", "CERN Document Server", "https://cds.cern.ch/oai2d", "CERN physics, engineering & computing monographs and reports", listOf("en", "fr"), "Physics", "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, ACADEMIC_RESEARCH, CS_PROGRAMMING), "https://cds.cern.ch"),
        oai(client, "mit_dspace_oai", "MIT DSpace Theses & Books", "https://dspace.mit.edu/oai/request", "MIT open-access theses, books, and technical reports", listOf("en"), "MIT Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, CS_PROGRAMMING, SCIENCE_ENGINEERING, ENGLISH_LIBRARIES), "https://dspace.mit.edu"),
        oai(client, "harvard_dash_oai", "Harvard DASH Repository", "https://dash.harvard.edu/oai/request", "Harvard scholarly open-access articles, books & dissertations", listOf("en"), "Harvard Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, HISTORY_HUMANITIES, ENGLISH_LIBRARIES), "https://dash.harvard.edu"),
        oai(client, "escholarship_oai", "UC eScholarship Repository", "https://escholarship.org/oai", "University of California open-access books & research", listOf("en"), "California Scholarship", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, OPEN_TEXTBOOKS, ENGLISH_LIBRARIES), "https://escholarship.org"),
        oai(client, "cambridge_apollo_oai", "Cambridge Apollo Repository", "https://www.repository.cam.ac.uk/oai/request", "University of Cambridge open-access theses & scholarly monographs", listOf("en"), "Cambridge Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, SCIENCE_ENGINEERING, HISTORY_HUMANITIES, ENGLISH_LIBRARIES), "https://www.repository.cam.ac.uk"),
        oai(client, "oxford_ora_oai", "Oxford Research Archive (ORA)", "https://ora.ox.ac.uk/oai", "University of Oxford open scholarly works & dissertations", listOf("en"), "Oxford Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, HISTORY_HUMANITIES, ENGLISH_LIBRARIES), "https://ora.ox.ac.uk"),
        oai(client, "scielo_oai", "SciELO Open Scientific Archive", "https://www.scielo.br/oai/scielo-oai.php", "Open-access scientific monographs & peer-reviewed publications", listOf("en", "es"), "SciELO Science", "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, ACADEMIC_RESEARCH, GENERAL_MULTIDISCIPLINARY), "https://www.scielo.org"),
      )

    val existingRestProviders =
      listOf(
        rest1(client, "openstax", "OpenStax Textbooks", "Free peer-reviewed university & AP textbooks (CC BY 4.0)", listOf("en", "es"), RestCatalogKind.OPENSTAX, "https://openstax.org/apps/cms/api/books/?format=json", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, MATH_STATS, SCIENCE_ENGINEERING, ENGLISH_LIBRARIES), listOf(BookFormat.PDF, BookFormat.HTML), SourceAccessType.OPEN_ACCESS, SourceFunctionalityStatus.FULLY_FUNCTIONAL, "https://openstax.org"),
        rest1(client, "open_textbook_library", "Open Textbook Library", "University of Minnesota peer-reviewed open textbooks", listOf("en"), RestCatalogKind.OPEN_TEXTBOOK_LIBRARY, "https://open.umn.edu/opentextbooks/textbooks.json", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, MATH_STATS, CS_PROGRAMMING, ENGLISH_LIBRARIES), listOf(BookFormat.PDF, BookFormat.EPUB, BookFormat.HTML), SourceAccessType.OPEN_ACCESS, SourceFunctionalityStatus.FULLY_FUNCTIONAL, "https://open.umn.edu/opentextbooks"),
        rest1(client, "arxiv", "arXiv e-Prints & Notes", "Open mathematics, computer science, and physics monographs", listOf("en"), RestCatalogKind.ARXIV, "https://export.arxiv.org/api/query", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, MATH_STATS, CS_PROGRAMMING, ACADEMIC_RESEARCH), listOf(BookFormat.PDF), SourceAccessType.OPEN_ACCESS, SourceFunctionalityStatus.FULLY_FUNCTIONAL, "https://arxiv.org"),
        rest1(client, "zenodo_books", "Zenodo Open Publications", "CERN open-access books, proceedings, and datasets", listOf("en", "fr", "de", "es"), RestCatalogKind.ZENODO_BOOKS, "https://zenodo.org/api/records", GENERAL_MULTIDISCIPLINARY, setOf(GENERAL_MULTIDISCIPLINARY, SCIENCE_ENGINEERING, ACADEMIC_RESEARCH), listOf(BookFormat.PDF, BookFormat.EPUB), SourceAccessType.OPEN_ACCESS, SourceFunctionalityStatus.FULLY_FUNCTIONAL, "https://zenodo.org"),
        rest1(client, "inspire_hep", "CERN INSPIRE-HEP", "Theoretical physics & mathematical physics literature", listOf("en"), RestCatalogKind.INSPIRE_HEP, "https://inspirehep.net/api/literature", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, MATH_STATS, ACADEMIC_RESEARCH), listOf(BookFormat.PDF), SourceAccessType.OPEN_ACCESS, SourceFunctionalityStatus.FULLY_FUNCTIONAL, "https://inspirehep.net"),
        rest1(client, "nasa_ntrs", "NASA Technical Reports", "Public aerospace engineering & math publications", listOf("en"), RestCatalogKind.NASA_NTRS, "https://ntrs.nasa.gov/api/citations/search", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, ACADEMIC_RESEARCH, ENGLISH_LIBRARIES), listOf(BookFormat.PDF), SourceAccessType.PUBLIC_DOMAIN, SourceFunctionalityStatus.FULLY_FUNCTIONAL, "https://ntrs.nasa.gov"),
        rest1(client, "eric_ed", "ERIC Education Library", "U.S. Dept of Education full-text educational resources", listOf("en"), RestCatalogKind.ERIC_ED, "https://api.ies.ed.gov/eric/", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, ACADEMIC_RESEARCH, ENGLISH_LIBRARIES), listOf(BookFormat.PDF), SourceAccessType.PUBLIC_DOMAIN, SourceFunctionalityStatus.FULLY_FUNCTIONAL, "https://eric.ed.gov"),
        rest1(client, "osti_gov", "OSTI.GOV Open Science", "U.S. Department of Energy scientific monographs", listOf("en"), RestCatalogKind.OSTI_GOV, "https://www.osti.gov/api/v1/records", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, ACADEMIC_RESEARCH), listOf(BookFormat.PDF), SourceAccessType.PUBLIC_DOMAIN, SourceFunctionalityStatus.FULLY_FUNCTIONAL, "https://www.osti.gov"),
        rest1(client, "worldbank_docs", "World Bank Open Knowledge", "Public economics, policy, and global development reports", listOf("en", "fr", "ar", "es"), RestCatalogKind.WORLDBANK_DOCS, "https://search.worldbank.org/api/v2/wds", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, GENERAL_MULTIDISCIPLINARY, ARABIC_LIBRARIES, FRENCH_LIBRARIES), listOf(BookFormat.PDF), SourceAccessType.OPEN_ACCESS, SourceFunctionalityStatus.FULLY_FUNCTIONAL, "https://openknowledge.worldbank.org"),
        rest1(client, "europepmc", "Europe PMC Open Access", "Biomedical & life sciences open research articles & books", listOf("en"), RestCatalogKind.EUROPEPMC, "https://www.ebi.ac.uk/europepmc/webservices/rest/search", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, ACADEMIC_RESEARCH), listOf(BookFormat.PDF), SourceAccessType.OPEN_ACCESS, SourceFunctionalityStatus.FULLY_FUNCTIONAL, "https://europepmc.org"),
        rest1(client, "pubmed_bookshelf", "NCBI PubMed Bookshelf", "Free biomedical & clinical reference books at NIH", listOf("en"), RestCatalogKind.PUBMED_BOOKSHELF, "https://eutils.ncbi.nlm.nih.gov/entrez/eutils", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, OPEN_TEXTBOOKS, ENGLISH_LIBRARIES), listOf(BookFormat.HTML), SourceAccessType.FREE, SourceFunctionalityStatus.SEARCH_ONLY, "https://www.ncbi.nlm.nih.gov/books"),
        rest1(client, "plos", "PLOS Open Science", "Open-access peer-reviewed scientific studies with PDFs", listOf("en"), RestCatalogKind.PLOS, "https://api.plos.org/search", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, ACADEMIC_RESEARCH), listOf(BookFormat.PDF), SourceAccessType.OPEN_ACCESS, SourceFunctionalityStatus.FULLY_FUNCTIONAL, "https://plos.org"),
        rest1(client, "biorxiv", "bioRxiv Preprints", "Open biology manuscripts & reviews (browser reading via DOI)", listOf("en"), RestCatalogKind.BIORXIV, "https://api.biorxiv.org/details/biorxiv/2024-01-01/2025-12-31/0", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, ACADEMIC_RESEARCH), listOf(BookFormat.HTML), SourceAccessType.OPEN_ACCESS, SourceFunctionalityStatus.SEARCH_ONLY, "https://www.biorxiv.org"),
        rest1(client, "medrxiv", "medRxiv Preprints", "Open health sciences & clinical preprints (browser reading via DOI)", listOf("en"), RestCatalogKind.MEDRXIV, "https://api.biorxiv.org/details/medrxiv/2024-01-01/2025-12-31/0", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, ACADEMIC_RESEARCH), listOf(BookFormat.HTML), SourceAccessType.OPEN_ACCESS, SourceFunctionalityStatus.SEARCH_ONLY, "https://www.medrxiv.org"),
        rest1(client, "crossref_books", "Crossref Open Books Index", "Global academic books & monographs metadata via DOI", listOf("en", "fr", "de", "es"), RestCatalogKind.CROSSREF_BOOKS, "https://api.crossref.org/works", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, GENERAL_MULTIDISCIPLINARY), listOf(BookFormat.HTML), SourceAccessType.FREE, SourceFunctionalityStatus.SEARCH_ONLY, "https://www.crossref.org"),
        rest1(client, "poetrydb", "PoetryDB Anthology", "Open API for classical English poetry collections", listOf("en"), RestCatalogKind.POETRYDB, "https://poetrydb.org/author", ENGLISH_LIBRARIES, setOf(ENGLISH_LIBRARIES, LITERATURE_PUBLIC_DOMAIN), listOf(BookFormat.HTML), SourceAccessType.PUBLIC_DOMAIN, SourceFunctionalityStatus.SEARCH_ONLY, "https://poetrydb.org"),
        rest1(client, "alquran_cloud", "AlQuran Cloud (القرآن)", "Verified multi-script & Arabic Quranic surah editions", listOf("ar", "en", "fr"), RestCatalogKind.ALQURAN_CLOUD, "https://api.alquran.cloud/v1/surah", ISLAMIC_HERITAGE, setOf(ISLAMIC_HERITAGE, ARABIC_LIBRARIES), listOf(BookFormat.HTML), SourceAccessType.FREE, SourceFunctionalityStatus.SEARCH_ONLY, "https://alquran.cloud"),
        rest1(client, "hadith_api", "Open Hadith Library", "Verified multilingual classical Hadith collections (AR/EN/FR)", listOf("ar", "en", "fr"), RestCatalogKind.HADITH_API, "https://cdn.jsdelivr.net/gh/fawazahmed0/hadith-api@1/editions.json", ISLAMIC_HERITAGE, setOf(ISLAMIC_HERITAGE, ARABIC_LIBRARIES), listOf(BookFormat.HTML), SourceAccessType.OPEN_ACCESS, SourceFunctionalityStatus.SEARCH_ONLY, "https://github.com/fawazahmed0/hadith-api"),
      )

    val newRestProviders =
      listOf(
        rest2(client, "loc_books", "Library of Congress Books", "Public-domain digitized historical books from the Library of Congress", listOf("en", "fr", "es"), AcademicRestKind.LOC_BOOKS, "https://www.loc.gov/books/", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, LITERATURE_PUBLIC_DOMAIN, ENGLISH_LIBRARIES), listOf(BookFormat.PDF, BookFormat.HTML), SourceAccessType.PUBLIC_DOMAIN, SourceFunctionalityStatus.FULLY_FUNCTIONAL, "https://www.loc.gov/books"),
        rest2(client, "chronicling_america", "Chronicling America (LOC)", "Historic newspapers and serialized periodicals archive (1777–1963)", listOf("en"), AcademicRestKind.CHRONICLING_AMERICA, "https://chroniclingamerica.loc.gov/search/titles/results/", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, ENGLISH_LIBRARIES), listOf(BookFormat.HTML), SourceAccessType.PUBLIC_DOMAIN, SourceFunctionalityStatus.SEARCH_ONLY, "https://chroniclingamerica.loc.gov"),
        rest2(client, "theses_fr", "Theses.fr • Thèses Françaises", "Official French national portal for doctoral theses & dissertations", listOf("fr", "en"), AcademicRestKind.THESES_FR, "https://theses.fr/api/v1/theses/recherche/", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, FRENCH_LIBRARIES), listOf(BookFormat.PDF, BookFormat.HTML), SourceAccessType.OPEN_ACCESS, SourceFunctionalityStatus.FULLY_FUNCTIONAL, "https://theses.fr"),
        rest2(client, "dblp", "DBLP Computer Science", "Comprehensive computer science books, conference & algorithm index", listOf("en"), AcademicRestKind.DBLP, "https://dblp.org/search/publ/api", CS_PROGRAMMING, setOf(CS_PROGRAMMING, ACADEMIC_RESEARCH, ENGLISH_LIBRARIES), listOf(BookFormat.HTML), SourceAccessType.OPEN_ACCESS, SourceFunctionalityStatus.SEARCH_ONLY, "https://dblp.org"),
        rest2(client, "semantic_scholar", "Semantic Scholar Open Graph", "AI-indexed open research papers, textbooks & direct PDFs", listOf("en"), AcademicRestKind.SEMANTIC_SCHOLAR, "https://api.semanticscholar.org/graph/v1/paper/search", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, CS_PROGRAMMING, SCIENCE_ENGINEERING), listOf(BookFormat.PDF, BookFormat.HTML), SourceAccessType.OPEN_ACCESS, SourceFunctionalityStatus.FULLY_FUNCTIONAL, "https://www.semanticscholar.org"),
        rest2(client, "openaire_graph", "OpenAIRE Research Graph", "European Commission interconnected open publications & monographs", listOf("en", "fr", "de", "es"), AcademicRestKind.OPENAIRE_GRAPH, "https://api.openaire.eu/graph/v1/researchProducts", GENERAL_MULTIDISCIPLINARY, setOf(GENERAL_MULTIDISCIPLINARY, ACADEMIC_RESEARCH), listOf(BookFormat.HTML), SourceAccessType.OPEN_ACCESS, SourceFunctionalityStatus.SEARCH_ONLY, "https://explore.openaire.eu"),
        rest2(client, "datacite_commons", "DataCite Open Commons", "Global DOI registry for open scholarly monographs & reports", listOf("en", "fr", "de"), AcademicRestKind.DATACITE_COMMONS, "https://api.datacite.org/dois", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, GENERAL_MULTIDISCIPLINARY), listOf(BookFormat.HTML), SourceAccessType.OPEN_ACCESS, SourceFunctionalityStatus.SEARCH_ONLY, "https://commons.datacite.org"),
        rest2(client, "osf_preprints", "OSF Preprints Archive", "Center for Open Science open manuscripts & preprints", listOf("en"), AcademicRestKind.OSF_PREPRINTS, "https://api.osf.io/v2/preprints/", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, ACADEMIC_RESEARCH, HISTORY_HUMANITIES), listOf(BookFormat.PDF), SourceAccessType.OPEN_ACCESS, SourceFunctionalityStatus.FULLY_FUNCTIONAL, "https://osf.io/preprints"),
        rest2(client, "figshare_open", "Figshare Open Science", "Open scientific books, figures, and research publications", listOf("en"), AcademicRestKind.FIGSHARE_OPEN, "https://api.figshare.com/v2/articles", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, ACADEMIC_RESEARCH), listOf(BookFormat.HTML), SourceAccessType.OPEN_ACCESS, SourceFunctionalityStatus.SEARCH_ONLY, "https://figshare.com"),
        rest2(client, "librivox_books", "LibriVox Public Classics", "Public-domain classical literature & Internet Archive text links", listOf("en", "fr", "de", "es"), AcademicRestKind.LIBRIVOX, "https://librivox.org/api/feed/audiobooks", LITERATURE_PUBLIC_DOMAIN, setOf(LITERATURE_PUBLIC_DOMAIN, ENGLISH_LIBRARIES), listOf(BookFormat.EPUB, BookFormat.HTML), SourceAccessType.PUBLIC_DOMAIN, SourceFunctionalityStatus.FULLY_FUNCTIONAL, "https://librivox.org"),
        rest2(client, "sefaria_texts", "Sefaria Classical Humanities", "Open-source digital canon of ancient Near Eastern & humanities texts", listOf("en"), AcademicRestKind.SEFARIA, "https://www.sefaria.org/api/index/", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, LITERATURE_PUBLIC_DOMAIN), listOf(BookFormat.HTML), SourceAccessType.PUBLIC_DOMAIN, SourceFunctionalityStatus.SEARCH_ONLY, "https://www.sefaria.org"),
        rest2(client, "bccampus_open", "BCcampus Open Textbooks", "Canadian university open-licensed textbooks & teaching guides", listOf("en", "fr"), AcademicRestKind.BCCAMPUS_OPEN, "https://open.bccampus.ca/wp-json/wp/v2/posts", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, ENGLISH_LIBRARIES, FRENCH_LIBRARIES), listOf(BookFormat.HTML), SourceAccessType.OPEN_ACCESS, SourceFunctionalityStatus.SEARCH_ONLY, "https://open.bccampus.ca"),
        rest2(client, "islamhouse_api", "IslamHouse Multilingual Library", "Multilingual Islamic & Arabic books, guides & PDFs (AR/EN/FR)", listOf("ar", "en", "fr", "es"), AcademicRestKind.ISLAMHOUSE, "https://api3.islamhouse.com/v3/paV29H2gm56kvLPy/main/books/{lang}/{lang}/1/20/json", ISLAMIC_HERITAGE, setOf(ISLAMIC_HERITAGE, ARABIC_LIBRARIES, FRENCH_LIBRARIES, ENGLISH_LIBRARIES), listOf(BookFormat.PDF, BookFormat.HTML), SourceAccessType.FREE, SourceFunctionalityStatus.FULLY_FUNCTIONAL, "https://islamhouse.com"),
        rest2(client, "tanzil_quran", "Tanzil Verified Quran Corpus", "Verified scholarly Unicode Quran metadata & text corpus", listOf("ar", "en"), AcademicRestKind.TANZIL_QURAN, "https://tanzil.net/res/text/metadata/quran-data.xml", ISLAMIC_HERITAGE, setOf(ISLAMIC_HERITAGE, ARABIC_LIBRARIES), listOf(BookFormat.HTML), SourceAccessType.PUBLIC_DOMAIN, SourceFunctionalityStatus.SEARCH_ONLY, "https://tanzil.net"),
        rest2(client, "hathitrust_bib", "HathiTrust Bibliographic API", "University library consortium ISBN & public-domain volume lookup", listOf("en", "fr", "ar"), AcademicRestKind.HATHITRUST_BIB, "https://catalog.hathitrust.org/api/volumes/brief/isbn/", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, GENERAL_MULTIDISCIPLINARY, ENGLISH_LIBRARIES), listOf(BookFormat.HTML), SourceAccessType.PUBLIC_DOMAIN, SourceFunctionalityStatus.SEARCH_ONLY, "https://www.hathitrust.org"),
        rest2(client, "quranenc_api", "QuranEnc • Translations & Tafsir", "Open multilingual Quran translations, meanings & tafsir PDF/EPUB portal", listOf("ar", "en", "fr", "es", "de"), AcademicRestKind.QURANENC, "https://quranenc.com/api/v1/", ISLAMIC_HERITAGE, setOf(ISLAMIC_HERITAGE, ARABIC_LIBRARIES, ENGLISH_LIBRARIES, FRENCH_LIBRARIES), listOf(BookFormat.PDF, BookFormat.EPUB, BookFormat.HTML), SourceAccessType.OPEN_ACCESS, SourceFunctionalityStatus.FULLY_FUNCTIONAL, "https://quranenc.com"),
        rest2(client, "hadeethenc_api", "HadeethEnc • Verified Hadith", "Open encyclopedia of authenticated Prophetic Hadith with explanations", listOf("ar", "en", "fr", "es", "de"), AcademicRestKind.HADEETHENC, "https://hadeethenc.com/api/v1/", ISLAMIC_HERITAGE, setOf(ISLAMIC_HERITAGE, ARABIC_LIBRARIES, ENGLISH_LIBRARIES, FRENCH_LIBRARIES), listOf(BookFormat.HTML), SourceAccessType.OPEN_ACCESS, SourceFunctionalityStatus.SEARCH_ONLY, "https://hadeethenc.com"),
        rest2(client, "turath_classical", "Turath • Classical Heritage", "Open digital index of Shamela & classical Arabic Islamic books", listOf("ar"), AcademicRestKind.TURATH_CLASSICAL, "https://api.turath.io/search", ISLAMIC_HERITAGE, setOf(ISLAMIC_HERITAGE, ARABIC_LIBRARIES, HISTORY_HUMANITIES), listOf(BookFormat.HTML), SourceAccessType.OPEN_ACCESS, SourceFunctionalityStatus.SEARCH_ONLY, "https://turath.io"),
        rest2(client, "quran_com_v4", "Quran.com Foundation Library", "Open Quran.com v4 API for Quranic surahs & classical tafsirs", listOf("ar", "en", "fr", "es"), AcademicRestKind.QURAN_COM_V4, "https://api.quran.com/api/v4/", ISLAMIC_HERITAGE, setOf(ISLAMIC_HERITAGE, ARABIC_LIBRARIES, ENGLISH_LIBRARIES, FRENCH_LIBRARIES), listOf(BookFormat.HTML), SourceAccessType.OPEN_ACCESS, SourceFunctionalityStatus.SEARCH_ONLY, "https://quran.com"),
      )

    return oaiProviders + existingRestProviders + newRestProviders
  }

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
    formats: List<BookFormat> = listOf(BookFormat.PDF, BookFormat.EPUB, BookFormat.HTML),
    status: SourceFunctionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
    authNote: String = "No authentication required (OAI-PMH 2.0)",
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
              authNote = authNote,
              primaryCategory = primaryCategory,
              categories = categories + primaryCategory,
              supportedFormats = formats,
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

  private fun rest1(
    client: OkHttpClient,
    id: String,
    name: String,
    tagline: String,
    langs: List<String>,
    kind: RestCatalogKind,
    endpointUrl: String,
    primaryCategory: LibraryCategory,
    categories: Set<LibraryCategory>,
    supportedFormats: List<BookFormat>,
    accessType: SourceAccessType,
    status: SourceFunctionalityStatus,
    officialUrl: String,
  ): RestCatalogProvider =
    RestCatalogProvider(
      client = client,
      config =
        RestCatalogSourceConfig(
          descriptor =
            ProviderDescriptor(
              id = id,
              name = name,
              tier = ProviderTier.FREE,
              tagline = tagline,
              supportedLanguages = langs,
              supportsIsbn = id == "open_textbook_library" || id == "crossref_books",
              requiresAuth = false,
              authNote = "No authentication required",
              primaryCategory = primaryCategory,
              categories = categories + primaryCategory,
              supportedFormats = supportedFormats,
              accessType = accessType,
              functionalityStatus = status,
              officialUrl = officialUrl,
              adapterType = "RestCatalogProvider",
            ),
          kind = kind,
          endpointUrl = endpointUrl,
        ),
    )

  private fun rest2(
    client: OkHttpClient,
    id: String,
    name: String,
    tagline: String,
    langs: List<String>,
    kind: AcademicRestKind,
    endpointUrl: String,
    primaryCategory: LibraryCategory,
    categories: Set<LibraryCategory>,
    supportedFormats: List<BookFormat>,
    accessType: SourceAccessType,
    status: SourceFunctionalityStatus,
    officialUrl: String,
  ): AcademicRestProvider =
    AcademicRestProvider(
      client = client,
      config =
        AcademicRestConfig(
          descriptor =
            ProviderDescriptor(
              id = id,
              name = name,
              tier = ProviderTier.FREE,
              tagline = tagline,
              supportedLanguages = langs,
              supportsIsbn = id == "hathitrust_bib",
              requiresAuth = false,
              authNote = "No authentication required",
              primaryCategory = primaryCategory,
              categories = categories + primaryCategory,
              supportedFormats = supportedFormats,
              accessType = accessType,
              functionalityStatus = status,
              officialUrl = officialUrl,
              adapterType = "AcademicRestProvider",
            ),
          kind = kind,
          endpointUrl = endpointUrl,
        ),
    )
}
