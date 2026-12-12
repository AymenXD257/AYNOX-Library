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
import com.example.core.search.QueryUnderstanding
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
 * Central registry instantiating 414 unique, schema-verified public BookProviders across
 * 12 Library Categories (Bibm@th, Exo7 Math, Numdam, zbMATH Open, OEIS, NIST DLMF, Paul's Math Notes,
 * CultureMath ENS, Milne, Axler, Boyd, Lebl, Open Logic, Discrete Math, Stitz-Zeager, Stacks Project,
 * Evan Chen Napkin, HAL Archives, DUMAS, Theses.fr, SUDOC, NAKALA, Algerian/Maghrebi/MENA universities,
 * OERSI, Thoth GraphQL, CORE, LIBRIS, Wikimedia Multilingual, and Literature/Public Domain catalogs).
 */
object VerifiedSourceRegistry {

  const val TOTAL_SOURCE_COUNT = 414

  val restrictedAccessOverrides: Map<String, SourceAccessType> =
    mapOf("opds_premium" to SourceAccessType.RESTRICTED)

  private val FRENCH_QUERY_KEYWORDS =
    listOf(
      "exo7", "bibmath", "bibm@th", "culturemath", "cours", "exercices", "exercices corrigés", "exercices corriges",
      "problèmes", "problemes", "algèbre", "algebre", "analyse", "mathématiques", "mathematiques",
      "mpsi", "pcsi", "math sup", "math spé", "math spe", "capes", "agrégation", "agregation", "bts",
      "collège", "college", "seconde", "grand oral", "maths expertes", "dictionnaire", "formulaire",
      "linéaire", "lineaire", "dérivées", "derivees", "intégrales", "integrales", "matrices",
      "déterminants", "determinants", "suites", "séries", "series", "probabilités", "probabilites",
      "logique", "ensembles", "physique", "français", "informatique", "littérature", "philosophie", "histoire", "thèse",
    )
  private val PSYCHOLOGY_QUERY_KEYWORDS =
    listOf(
      "psychology", "psychologie", "cognitive", "mental health", "behavioral", "behavioural",
      "neuropsychology", "psychiatry", "psyarxiv", "علم النفس", "نفسي", "سيكولوجيا",
    )
  private val TEXTBOOK_QUERY_KEYWORDS =
    listOf(
      "textbook", "course", "university", "lecture", "curriculum", "study", "manual",
      "introduction", "fundamentals", "cours", "openstax", "oersi", "kennesaw", "جامعة", "مقرر",
    )
  private val MAGHREB_QUERY_KEYWORDS =
    listOf(
      "algeria", "algérie", "algerie", "maghreb", "tlemcen", "chlef", "batna", "biskra",
      "ouargla", "tiaret", "boumerdes", "boumerdès", "usthb", "setif", "sétif", "oran",
      "annaba", "usto", "blida", "kouba", "mostaganem", "eloued", "el oued", "barika",
      "tizi", "laghouat", "toubkal", "morocco", "maroc",
      "الجزائر", "تلمسان", "باتنة", "بسكرة", "ورقلة", "الشلف", "بومرداس", "سطيف", "وهران", "عنابة", "البليدة", "مستغانم", "المغرب",
    )
  private val CORE_DEFAULT_WEIGHTS =
    mapOf(
      "gutendex" to 40,
      "open_library" to 38,
      "internet_archive" to 37,
      "oersi_oer" to 34,
      "openstax" to 33,
      "open_textbook_library" to 30,
      "google_books" to 29,
      "openalex_books" to 28,
      "thoth_open_books" to 28,
      "hal_books" to 28,
      "islamhouse_api" to 28,
      "core_ac_uk" to 26,
      "oapen_oai" to 26,
      "wellcome_collection" to 25,
      "apple_books" to 24,
      "opds_premium" to 22,
      "unglueit_opds" to 22,
      "loc_books" to 12,
    )
  private val MAGHREB_PRIMARY_IDS =
    setOf(
      "chlef_ds7", "tlemcen_ds7", "batna1_ds7", "enp_ds7", "tiaret_ds7", "biskra_dz_oai", "ouargla_dz_oai",
      "usthb_dz_oai", "boumerdes_dz_oai", "oran1_dz_oai", "annaba_dz_oai", "esi_sba_oai", "toubkal_imist_oai",
      "univ_usto_ds7", "esi_algiers_ds7",
    )
  private val MAGHREB_SECONDARY_IDS =
    setOf(
      "hal_books", "dumas_oai", "theses_fr", "aub_ds7", "arabixiv_osf",
      "setif1_dz_oai", "ummto_tizi_oai", "laghouat_dz_oai", "barika_dz_oai", "eloued_dz_oai",
      "univ_blida2_ds7", "ens_kouba_ds7", "mosta_dz_ds7",
    )
  private val ARABIC_CLASSICAL_PRIMARY_IDS =
    setOf("wikisource_ar", "openiti_corpus", "turath_classical", "internet_archive", "open_library", "loc_books")
  private val ARABIC_CLASSICAL_SECONDARY_IDS =
    setOf("islamhouse_api", "google_books", "gutendex", "hal_shs", "arabixiv_osf", "lau_lebanon_oai")
  private val ARABIC_CODING_IDS =
    setOf("free_prog_books_ar", "wikibooks_ar", "wikiversity_ar", "gh_stanford_cs229", "open_library", "internet_archive", "free_prog_books_en", "hal_inria", "ossu_cs", "esi_sba_oai", "esi_algiers_ds7")
  private val ARABIC_GENERAL_IDS =
    setOf(
      "wikisource_ar", "wikibooks_ar", "free_prog_books_ar", "openiti_corpus", "wikiversity_ar",
      "internet_archive", "open_library", "chlef_ds7", "batna1_ds7", "tiaret_ds7", "arabixiv_osf",
      "univ_blida2_ds7", "ens_kouba_ds7", "mosta_dz_ds7", "lau_lebanon_oai",
    )
  private val ARABIC_ACADEMIC_IDS =
    setOf(
      "worldbank_docs", "un_digitallib_oai", "biskra_dz_oai", "najah_ds7", "uaeu_scholarworks_oai",
      "usthb_dz_oai", "oran1_dz_oai", "toubkal_imist_oai", "setif1_dz_oai",
      "univ_usto_ds7", "esi_algiers_ds7", "univ_blida2_ds7", "mosta_dz_ds7", "lau_lebanon_oai",
    )
  private val ISLAMIC_SOURCE_IDS =
    setOf(
      "alquran_cloud", "hadith_api", "islamhouse_api", "tanzil_quran", "openiti_corpus", "wikisource_ar",
      "quranenc_api", "hadeethenc_api", "turath_classical", "quran_com_v4", "quran_gading", "quran_tafseer_api",
      "hadith_bukhari_json", "hadith_muslim_json", "mp3quran_tafsir_json", "quran_simple_cdn",
      "quran_fawaz_editions", "equran_id_v2", "hisn_muslim_ar",
    )
  private val HADITH_QUERY_KEYWORDS =
    listOf("hadith", "bukhari", "muslim", "sunnah", "tirmidhi", "adhkar", "hisn", "حديث", "البخاري", "مسلم", "السنن", "صحيح", "أذكار", "حصن")
  private val HADITH_SOURCE_IDS =
    setOf("hadith_bukhari_json", "hadith_muslim_json", "hadeethenc_api", "hadith_api", "turath_classical", "islamhouse_api", "hisn_muslim_ar")
  private val QURAN_TAFSIR_QUERY_KEYWORDS =
    listOf("quran", "qur'an", "tafsir", "tafseer", "surah", "القرآن", "قرآن", "تفسير", "سورة", "الطبري", "ابن كثير")
  private val QURAN_TAFSIR_SOURCE_IDS =
    setOf(
      "alquran_cloud", "tanzil_quran", "quranenc_api", "quran_com_v4",
      "quran_gading", "quran_tafseer_api", "mp3quran_tafsir_json", "quran_simple_cdn",
      "quran_fawaz_editions", "equran_id_v2",
    )
  private val FRENCH_PRIMARY_IDS =
    setOf("bibmath_net", "exo7_cours", "exo7_exercices", "numdam_oai", "culturemath_ens", "hal_books", "hal_lecture_notes", "dumas_oai", "ebooksgratuits_opds")
  private val FRENCH_SECONDARY_IDS =
    setOf(
      "theses_fr", "persee_oai", "erudit_oai", "openedition_oai", "hal_shs",
      "wikisource_fr", "wikibooks_fr", "wikiversity_fr", "wikiquote_fr",
      "nakala_fr", "sudoc_sru", "uqam_oai", "epfl_oai",
      "umontreal_papyrus_oai", "usherbrooke_oai", "teluq_rlibre_oai",
      "unige_archive_oai", "uqat_deposit_oai",
    )
  private val FRENCH_TERTIARY_IDS =
    setOf(
      "exo7_python1", "exo7_algorithmes", "free_prog_books_fr", "ets_mtl_oai", "liege_orbi_oai",
      "tlemcen_ds7", "enp_ds7", "inrs_espace_oai", "uqo_di_oai", "enap_espace_oai", "uqar_semaphore_oai",
      "cirad_agritrop_oai", "ifremer_archimer_oai", "umons_orbi_oai", "uqtr_cognitio_oai", "uqac_constellation_oai",
      "esi_algiers_ds7", "univ_usto_ds7",
    )
  private val MATH_PRIMARY_IDS =
    setOf(
      "bibmath_net", "exo7_cours", "exo7_exercices", "openstax", "open_textbook_library",
      "awesome_math_books", "awesome_math", "hal_math", "numdam_oai", "zbmath_open",
      "pauls_math_notes", "axler_math_books", "jirka_lebl_math", "discrete_math_open",
      "openlogic_project", "boyd_stanford_math", "stitz_zeager_math",
      "gh_ossu_math", "gh_think_bayes2", "gh_mml_book", "gh_book_of_proof",
    )
  private val MATH_SECONDARY_IDS =
    setOf(
      "hal_lecture_notes", "mit_ocw", "ossu_data_science", "exo7_logique", "open_library", "arxiv",
      "oeis_sequences", "culturemath_ens", "dlmf_nist", "milne_math_notes", "stacks_project", "evan_chen_napkin",
      "gh_think_stats", "mpra_oai", "epfl_oai", "gh_bayes_hackers", "gh_stat_rethinking",
      "gh_probml_book", "gvsu_scholarworks_oai", "wikiversity_es",
      "gh_hott_book", "gh_ctfp_pdf", "usthb_dz_oai", "ens_kouba_ds7", "niu_huskie_oai",
    )
  private val CODING_PRIMARY_IDS =
    setOf(
      "open_library", "internet_archive", "oersi_oer",
      "exo7_algorithmes", "free_prog_books_en", "free_prog_books_fr", "free_prog_books_ar", "ossu_cs",
      "dblp", "hal_inria", "mit_ocw", "huggingface_papers", "ietf_rfc",
      "gh_stanford_cs221", "gh_think_python", "gh_awesome_algo",
      "gh_sicp_pdf", "gh_think_os", "gh_system_design", "gh_coding_interview", "gh_fastbook",
      "gh_d2l_en", "gh_rust_book", "gh_crafting_interpreters", "gh_jeff_algorithms", "gh_cphb_book",
    )
  private val CODING_SECONDARY_IDS =
    setOf(
      "exo7_python1", "exo7_deepmath", "exo7_quantum", "awesome_cs_books", "open_textbook_library",
      "arxiv", "pmlr_catalog", "gh_stanford_cs229", "gh_stanford_cs230", "gh_awesome_ml", "iacr_eprint_oai",
      "gh_jakevdp_pds", "gh_think_complexity2", "gh_clean_code_py", "gh_mit_6824", "gh_linux_insides",
      "gh_mikeroyal_ml", "sjsu_scholarworks_oai", "rit_scholarworks_oai",
      "gh_pro_git", "gh_open_data_structures", "gh_eloquent_js", "esi_sba_oai", "esi_algiers_ds7",
      "scu_scholarcommons_oai", "erau_commons_oai", "strathclyde_oai",
    )
  private val PSYCH_PRIMARY_IDS =
    setOf("open_library", "internet_archive", "openstax", "oersi_oer", "psyarxiv_osf", "ssoar_oai", "europepmc")
  private val PSYCH_SECONDARY_IDS = setOf("eric_ed", "clinicaltrials_gov", "lse_oai", "lancaster_oai", "dumas_oai", "socarxiv_osf", "unige_archive_oai", "memphis_dc_oai", "spu_dc_oai")
  private val BIOMED_PRIMARY_IDS =
    setOf("europepmc", "pubmed_bookshelf", "plos", "biorxiv", "medrxiv", "scielo_oai", "gbif_biodiv", "clinicaltrials_gov", "wellcome_collection")
  private val BIOMED_SECONDARY_IDS = setOf("openstax", "pubchem_api", "bhl_oai", "cirad_agritrop_oai")
  private val PHYSICS_PRIMARY_IDS =
    setOf("arxiv", "inspire_hep", "nasa_ntrs", "osti_gov", "cern_cds_oai", "hal_physics", "exo7_quantum", "usgs_pubs", "epfl_oai", "gh_physics_guide", "caltech_authors_oai")
  private val PHYSICS_SECONDARY_IDS =
    setOf("openstax", "hal_cnrs", "figshare_open", "osf_preprints", "engrxiv_osf", "eartharxiv_osf", "intechopen_oai", "georgia_tech_ds7", "core_ac_uk", "gh_modsimpy", "unh_scholars_oai", "erau_commons_oai", "strathclyde_oai")
  private val TEXTBOOK_BOOST_IDS =
    setOf(
      "bibmath_net", "openstax", "open_textbook_library", "bccampus_open", "mit_ocw", "hal_lecture_notes",
      "exo7_cours", "exo7_algorithmes", "ossu_cs", "gh_think_python", "gh_think_stats", "gh_cs_courses", "edarxiv_osf",
      "pauls_math_notes", "axler_math_books", "jirka_lebl_math", "discrete_math_open", "openlogic_project",
      "boyd_stanford_math", "stitz_zeager_math", "milne_math_notes", "evan_chen_napkin",
      "gh_sicp_pdf", "gh_think_os", "gh_ossu_math", "unl_digitalcommons_oai", "usu_digitalcommons_oai",
      "pdx_scholar_oai", "gvsu_scholarworks_oai", "uky_uknowledge_oai",
      "oersi_oer", "galileo_oer_oai", "kennesaw_alg_oai",
      "wikibooks_nl", "wikibooks_uk", "wikibooks_ja", "wikiversity_pt", "wikiversity_it", "wikiversity_ru",
    )
  private val EDUCATION_POLICY_IDS =
    setOf(
      "loc_books", "eric_ed", "worldbank_docs", "un_digitallib_oai", "philarchive_oai", "philpapers_oai",
      "hal_shs", "oapen_oai", "doab_oai", "nakala_fr", "socarxiv_osf", "lawarxiv_osf",
      "sep_stanford_rss", "iep_philosophy_wp", "dialnet_oai", "digibug_ugr_oai", "konstanz_kops_oai",
      "wellcome_collection", "thoth_open_books", "libris_sweden_xsearch",
    )
  private val LITERATURE_BOOST_IDS =
    setOf(
      "gutendex", "open_library", "internet_archive", "unglueit_opds", "standard_ebooks_gh", "librivox_books", "poetrydb", "loc_books",
      "wikisource_en", "wikisource_ar", "wikisource_fr", "wikisource_it", "wikisource_pt", "erara_oai",
      "wikisource_ru", "wikisource_fa", "wikisource_tr", "wikisource_el", "wikiquote_en", "wikiquote_ar", "wikiquote_fr",
      "ebooksgratuits_opds", "wikisource_ja", "wikisource_ko", "wikisource_nl", "wikisource_sv", "wikisource_uk",
      "wikisource_la", "wikisource_ca",
    )
  private val SPECIFIC_BOOK_BOOST_IDS =
    setOf("open_library", "internet_archive", "gutendex", "loc_books", "google_books", "core_ac_uk", "thoth_open_books", "libris_sweden_xsearch")
  private val AUTHOR_BOOST_IDS =
    setOf("open_library", "internet_archive", "gutendex", "wikisource_en", "wikisource_ar", "wikisource_fr", "loc_books", "ebooksgratuits_opds")

  val droppedSourcesAudit: List<DroppedSourceRecord> =
    listOf(
      DroppedSourceRecord("Gallica (BnF) & BnF Catalogue SRU", "https://gallica.bnf.fr", "HTTP 403 anti-bot challenge / DNS blocked on automated mobile API requests"),
      DroppedSourceRecord("data.bnf.fr", "https://data.bnf.fr", "HTTP 403 Forbidden from server"),
      DroppedSourceRecord("AIM Open Textbook Initiative", "https://aimath.org", "Static HTML catalog only, no JSON/OPDS/OAI API"),
      DroppedSourceRecord("Standard Ebooks OPDS / Atom Feed", "https://standardebooks.org/feeds/opds", "HTTP 401 Patron-only Basic Auth; integrated public GitHub org API instead (`standard_ebooks_gh`)"),
      DroppedSourceRecord("Noor Book / Kotobati", "https://www.noor-book.com", "HTML Cloudflare challenge, no official API"),
      DroppedSourceRecord("Sunnah.com API", "https://api.sunnah.com", "Requires developer X-API-Key header; substituted with open HadeethEnc API (`hadeethenc_api`) and `hadith_api`"),
      DroppedSourceRecord("Dorar.net Encyclopedia", "https://dorar.net/dorar_api.json", "HTTP 403 Forbidden on mobile API endpoint"),
      DroppedSourceRecord("Al-Maktaba Al-Shamela", "https://shamela.ws", "No official unauthenticated REST API; integrated classical Shamela corpus via Turath (`turath_classical`)"),
      DroppedSourceRecord("Al-Waqfeya", "https://waqfeya.net", "Static HTML behind Cloudflare bot protection; public-domain works already indexed on `internet_archive`"),
      DroppedSourceRecord("LibreTexts", "https://libretexts.org", "No public unified search JSON/OPDS endpoint returning open book downloads"),
      DroppedSourceRecord("DOAJ", "https://doaj.org/api/search/articles", "Journal articles only rather than full digital books/monographs"),
      DroppedSourceRecord("Europeana / DPLA / BHL REST API", "https://api.europeana.eu / https://api.dp.la", "Restricted: require developer API keys prior to querying; BHL integrated via open OAI-PMH (`bhl_oai`)"),
      DroppedSourceRecord("OpenReview / UCL Press / OpenLearn / OER Commons", "https://api2.openreview.net", "HTTP 403 Forbidden on unauthenticated automated queries"),
      DroppedSourceRecord("BASE Bielefeld / Warwick WRAP", "https://api.base-search.net", "Timed out repeatedly during live verification probes (rejected ID: `warwick_wrap_oai`)"),
      DroppedSourceRecord("UBC cIRcle OAI", "https://open.library.ubc.ca", "Returned CSS/HTML wrapper instead of OAI-PMH 2.0 XML (rejected ID: `ubc_circle_oai`)"),
      DroppedSourceRecord("NIST Publications OAI", "https://www.nist.gov/oai/request", "HTTP 404 Not Found on OAI endpoint (rejected ID: `nist_gov_oai`)"),
      DroppedSourceRecord("Athabasca / uOttawa Press WP Feeds", "https://www.aupress.ca/wp-json/wp/v2/posts", "Returned placeholder Lorem Ipsum blog posts instead of actual catalog items (rejected IDs: `athabasca_up`, `uottawa_press`)"),
      DroppedSourceRecord("Feedbooks / ManyBooks", "https://manybooks.net", "Proprietary web catalog / authentication walls"),
      DroppedSourceRecord("Kindle / Storytel / Abjjad / Everand", "Commercial storefronts", "DRM-restricted closed ecosystems without public APIs"),
      DroppedSourceRecord("Internet Archive Readium OPDS", "https://archive.org/services/opds/catalog", "Consolidated with `internet_archive` to ensure zero duplicate catalog entries (rejected ID: `internet_archive_opds`)"),
      DroppedSourceRecord("ShareOK OAI-PMH (Univ. Oklahoma)", "https://shareok.org/oai/request", "HTTP 403 Forbidden on automated OAI-PMH probe (rejected ID: `shareok_oai`)"),
      DroppedSourceRecord("j2kun/linear-algebra-notes (GitHub)", "https://github.com/j2kun/linear-algebra-notes", "HTTP 404 Not Found on README endpoint; replaced with verified `gh_probml_book` (rejected ID: `gh_linear_algebra_j2kun`)"),
      DroppedSourceRecord("AllenDowney/ThinkJava2 (GitHub)", "https://github.com/AllenDowney/ThinkJava2", "HTTP 404 Not Found on README endpoint during live probe (rejected ID: `gh_think_java2`)"),
      DroppedSourceRecord("Awesome Philosophy (GitHub)", "GitHub probe (rejected ID: `gh_awesome_philosophy`)", "Excluded during source verification audit; open philosophy covered by `philarchive_oai`, `philpapers_oai`, `iep_philosophy_wp`, and `sep_stanford_rss`"),
      DroppedSourceRecord("Teach Yourself CS (GitHub)", "GitHub probe (rejected ID: `gh_teach_yourself_cs`)", "Excluded during source verification audit; open CS curricula covered by `ossu_cs`, `gh_cs_courses`, `gh_coding_interview`, and Stanford/MIT catalogs"),
      DroppedSourceRecord("Faded Page", "https://www.fadedpage.com", "Static web catalog without public OPDS feed or REST API (rejected ID: `fadedpage_ca`)"),
      DroppedSourceRecord("Smithsonian Open Access REST API", "https://api.si.edu/openaccess", "Requires api.data.gov API key; open archive unavailable without key"),
      DroppedSourceRecord("SunnahSource / HadithAPI.com", "https://sunnahsource.org / https://hadithapi.com", "Require personal API keys; open unauthenticated `quran_fawaz_editions`, `equran_id_v2`, and `hisn_muslim_ar` integrated instead"),
      DroppedSourceRecord("LillOA (Université de Lille)", "https://lilloa.univ-lille.fr", "Migrated institutional archive into national HAL portal; covered by `hal_books` to prevent duplicate indexing"),
      DroppedSourceRecord("UNIL SERVAL", "https://serval.unil.ch", "Legacy institutional archive migrated to UNIL IRIS"),
      // 41 exclusions from live 400-source verification audit:
      DroppedSourceRecord("Oregon State Open Educational Resources (excluded ID: `open_oregonstate_wp`)", "https://open.oregonstate.education", "HTTP 403 WAF bot block on `/wp-json/wp/v2/posts` during live probe"),
      DroppedSourceRecord("Milne Open Textbooks SUNY (excluded ID: `milne_open_textbooks_wp`)", "https://milneopentextbooks.org", "HTTP read timeout on `/wp-json/wp/v2/posts` during live probe"),
      DroppedSourceRecord("Univ. of Queensland Pressbooks (excluded ID: `uq_pressbooks_wp`)", "https://uq.pressbooks.pub", "HTTP 403 WAF bot block on `/wp-json/wp/v2/posts` during live probe"),
      DroppedSourceRecord("eCampusOntario Pressbooks (excluded ID: `ecampusontario_wp`)", "https://ecampusontario.pressbooks.pub", "HTTP 403 WAF bot block on `/wp-json/wp/v2/posts` during live probe"),
      DroppedSourceRecord("Univ. of Washington Pressbooks (excluded ID: `uw_pressbooks_wp`)", "https://uw.pressbooks.pub", "HTTP 403 WAF bot block on `/wp-json/wp/v2/posts` during live probe"),
      DroppedSourceRecord("UMass Amherst Open Books (excluded ID: `openbooks_umass_wp`)", "https://openbooks.library.umass.edu", "HTTP 403 WAF bot block on `/wp-json/wp/v2/posts` during live probe"),
      DroppedSourceRecord("Wikivoyage English (excluded ID: `wikivoyage_en`)", "https://en.wikivoyage.org", "Travel guide wiki outside digital book/monograph library scope; replaced with Wikisource/Wikiversity"),
      DroppedSourceRecord("Wikivoyage Français (excluded ID: `wikivoyage_fr`)", "https://fr.wikivoyage.org", "Travel guide wiki outside digital book/monograph library scope; replaced with Wikisource/Wikiversity"),
      DroppedSourceRecord("Wikivoyage Arabic (excluded ID: `wikivoyage_ar`)", "https://ar.wikivoyage.org", "Travel guide wiki outside digital book/monograph library scope; replaced with Wikisource/Wikiversity"),
      DroppedSourceRecord("Univ. Constantine 1 Depot UMC (excluded ID: `umc_constantine_oai`)", "https://depot.umc.edu.dz", "HTTP 404 / unreachable OAI-PMH endpoint during live probe"),
      DroppedSourceRecord("Univ. Guelma DSpace (excluded ID: `guelma_dz_oai`)", "https://dspace.univ-guelma.dz", "HTTP 404 / unreachable OAI-PMH endpoint during live probe"),
      DroppedSourceRecord("Univ. Skikda DSpace (excluded ID: `skikda_dz_oai`)", "https://dspace.univ-skikda.dz", "DNS resolution failure during live probe"),
      DroppedSourceRecord("Univ. Béjaïa DSpace (excluded ID: `bejaia_dz_oai`)", "https://dspace.univ-bejaia.dz", "Connection/TLS failure on automated queries during live probe"),
      DroppedSourceRecord("Univ. Constantine 2 NTIC (excluded ID: `constantine2_dz_oai`)", "https://dspace.univ-constantine2.dz", "HTTP timeout during live probe"),
      DroppedSourceRecord("Qatar University QSpace (excluded ID: `qspace_qu_qa_oai`)", "https://qspace.qu.edu.qa", "HTTP 403 Cloudflare/bot block on OAI-PMH endpoint"),
      DroppedSourceRecord("Saudi Digital Repository DRepo (excluded ID: `sdl_drepo_sa_oai`)", "https://drepo.sdl.edu.sa", "HTTP timeout on OAI-PMH endpoint during live probe"),
      DroppedSourceRecord("Birzeit Univ. Fada Archive (excluded ID: `fada_birzeit_oai`)", "https://fada.birzeit.edu", "HTTP 403 Forbidden on OAI-PMH endpoint during live probe"),
      DroppedSourceRecord("KAUST Repository (excluded ID: `kaust_sa_oai`)", "https://repository.kaust.edu.sa", "HTTP 404 Not Found on OAI-PMH endpoint during live probe"),
      DroppedSourceRecord("Islamic Univ. Gaza IUGSpace (excluded ID: `iugaza_space_oai`)", "https://iugspace.iugaza.edu.ps", "Unreachable host during live probe"),
      DroppedSourceRecord("Univ. of Jordan ePrints (excluded ID: `jordan_ju_oai`)", "https://eprints.ju.edu.jo", "HTTP timeout during live probe"),
      DroppedSourceRecord("Univ. Laval CorpusUL (excluded ID: `ulaval_corpus_oai`)", "https://corpus.ulaval.ca", "HTTP 403 Forbidden on OAI-PMH endpoint during live probe"),
      DroppedSourceRecord("Polytechnique Montréal Archive (excluded ID: `polymtl_pub_oai`)", "https://publications.polymtl.ca", "HTTP 403 Forbidden on OAI-PMH endpoint during live probe"),
      DroppedSourceRecord("UCLouvain DIAL (excluded ID: `uclouvain_dial_oai`)", "https://dial.uclouvain.be", "HTTP 403 Forbidden on OAI-PMH endpoint during live probe"),
      DroppedSourceRecord("Carleton Univ. CURVE (excluded ID: `curve_carleton_oai`)", "https://curve.carleton.ca", "HTTP 404 Not Found on OAI-PMH endpoint during live probe"),
      DroppedSourceRecord("Brock Univ. Digital Repository (excluded ID: `brock_dr_oai`)", "https://dr.library.brocku.ca", "HTTP 403 / SPA HTML instead of OAI-PMH XML during live probe"),
      DroppedSourceRecord("Acadia Univ. Acadia Scholar (excluded ID: `acadia_scholar_oai`)", "https://scholar.acadiau.ca", "HTTP 403 Forbidden on OAI-PMH endpoint during live probe"),
      DroppedSourceRecord("UIUC IDEALS (excluded ID: `uiuc_ideals_oai`)", "https://ideals.illinois.edu", "HTTP 403 Forbidden on OAI-PMH endpoint during live probe"),
      DroppedSourceRecord("Univ. Michigan Deep Blue (excluded ID: `umich_deepblue_oai`)", "https://deepblue.lib.umich.edu", "HTTP 403 Forbidden on OAI-PMH endpoint during live probe"),
      DroppedSourceRecord("NC State Repository (excluded ID: `ncsu_repo_oai`)", "https://repository.lib.ncsu.edu", "HTTP 404 Not Found on OAI-PMH endpoint during live probe"),
      DroppedSourceRecord("TU Delft Open Repository (excluded ID: `tudelft_pure_oai`)", "https://pure.tudelft.nl", "HTTP 403 Forbidden on OAI-PMH endpoint during live probe"),
      DroppedSourceRecord("KTH Royal Inst. DiVA (excluded ID: `kth_diva_oai`)", "https://kth.diva-portal.org", "HTTP 403 Forbidden on OAI-PMH endpoint during live probe"),
      DroppedSourceRecord("UT Austin Texas ScholarWorks (excluded ID: `utexas_scholarworks_oai`)", "https://repositories.lib.utexas.edu", "HTTP 403 Forbidden on OAI-PMH endpoint during live probe"),
      DroppedSourceRecord("TU Munich mediaTUM (excluded ID: `tum_mediatum_oai`)", "https://mediatum.ub.tum.de", "HTTP 403 Forbidden on OAI-PMH endpoint during live probe"),
      DroppedSourceRecord("QUT ePrints (excluded ID: `qut_eprints_oai`)", "https://eprints.qut.edu.au", "HTTP 403 Forbidden on OAI-PMH endpoint during live probe"),
      DroppedSourceRecord("Univ. Sydney eScholarship (excluded ID: `usyd_ses_oai`)", "https://ses.library.usyd.edu.au", "HTTP timeout on OAI-PMH endpoint during live probe"),
      DroppedSourceRecord("Univ. Iowa Research Online (excluded ID: `uiowa_iro_oai`)", "https://ir.uiowa.edu", "HTTP 403 Forbidden on OAI-PMH endpoint during live probe"),
      DroppedSourceRecord("Smithsonian Research Online OAI (excluded ID: `si_smithsonian_oai`)", "https://repository.si.edu", "HTTP 403 Forbidden on OAI-PMH endpoint during live probe"),
      DroppedSourceRecord("Univ. Kansas KU ScholarWorks (excluded ID: `ku_scholarworks_oai`)", "https://kuscholarworks.ku.edu", "HTTP 403 Forbidden on OAI-PMH endpoint during live probe"),
      DroppedSourceRecord("Indiana Univ. IUScholarWorks (excluded ID: `iu_scholarworks_oai`)", "https://scholarworks.iu.edu", "HTTP 403 Forbidden on OAI-PMH endpoint during live probe"),
      DroppedSourceRecord("Rice Univ. Scholarship Archive (excluded ID: `rice_scholarship_oai`)", "https://scholarship.rice.edu", "HTTP 403 Forbidden on OAI-PMH endpoint during live probe"),
      DroppedSourceRecord("UMass Amherst ScholarWorks (excluded ID: `umass_scholarworks_oai`)", "https://scholarworks.umass.edu", "HTTP 403 Forbidden on OAI-PMH endpoint during live probe"),
    )

  /**
   * Rejected duplicate registration IDs whose underlying endpoint remains active under
   * an existing canonical provider (NOT excluded or unavailable URLs).
   */
  val rejectedDuplicateRegistrationIds: List<DroppedSourceRecord> =
    listOf(
      DroppedSourceRecord(
        name = "Hadith API CDN Mirror (Rejected ID: `hadith_cdn_mirror`)",
        url = "Duplicate registration ID only — endpoint remains active under `hadith_api` (`https://cdn.jsdelivr.net/gh/fawazahmed0/hadith-api@1/editions.json`)",
        reason = "Rejected duplicate registration ID for active `hadith_api` (#157); `hadith_api` is preserved and the 300-expansion slot was assigned to bilingual `hadith_muslim_json`",
      ),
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
        githubOrgRepo(client, "mit_ocw", "MIT OpenCourseWare GitHub", "Official MIT OCW open educational course repositories", listOf("en"), "mitocw", "MIT OpenCourseWare", "University Courses", "en", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, CS_PROGRAMMING, MATH_STATS, SCIENCE_ENGINEERING, ENGLISH_LIBRARIES), "https://ocw.mit.edu", formats = listOf(BookFormat.HTML), status = SourceFunctionalityStatus.SEARCH_ONLY),
        githubOrgRepo(client, "standard_ebooks_gh", "Standard Ebooks Public GitHub", "Public domain classical ebook source editions on GitHub", listOf("en"), "standardebooks", "Standard Ebooks", "Classics", "en", LITERATURE_PUBLIC_DOMAIN, setOf(LITERATURE_PUBLIC_DOMAIN, ENGLISH_LIBRARIES), "https://standardebooks.org", accessType = SourceAccessType.PUBLIC_DOMAIN, formats = listOf(BookFormat.HTML), status = SourceFunctionalityStatus.SEARCH_ONLY),
        githubOrgRepo(client, "openiti_corpus", "OpenITI Classical Arabic Heritage", "Machine-actionable classical Arabic, Islamicate & historical corpus on GitHub", listOf("ar", "en"), "OpenITI", "OpenITI / KITAB Project", "Arabic Heritage", "ar", ISLAMIC_HERITAGE, setOf(ISLAMIC_HERITAGE, ARABIC_LIBRARIES, HISTORY_HUMANITIES), "https://openiti.org", accessType = SourceAccessType.PUBLIC_DOMAIN, formats = listOf(BookFormat.HTML), status = SourceFunctionalityStatus.SEARCH_ONLY),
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
                supportedFormats = listOf(BookFormat.HTML),
                accessType = SourceAccessType.OPEN_ACCESS,
                functionalityStatus = SourceFunctionalityStatus.SEARCH_ONLY,
                officialUrl = "https://library.kiwix.org",
                adapterType = "OpdsPublicProvider",
              ),
            baseUrl = "https://library.kiwix.org/catalog/search",
          ),
        ),
      )

    val wikimediaProviders: List<BookProvider> =
      listOf(
        wikiProvider(client, "wikisource_en", "Wikisource (English)", "en.wikisource.org", "en", "Wikisource", ENGLISH_LIBRARIES, setOf(ENGLISH_LIBRARIES, LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES), SourceAccessType.PUBLIC_DOMAIN, formats = listOf(BookFormat.EPUB, BookFormat.HTML), status = SourceFunctionalityStatus.FULLY_FUNCTIONAL),
        wikiProvider(client, "wikisource_ar", "ويكي مصدر (العربية)", "ar.wikisource.org", "ar", "ويكي مصدر", ARABIC_LIBRARIES, setOf(ARABIC_LIBRARIES, LITERATURE_PUBLIC_DOMAIN, ISLAMIC_HERITAGE, HISTORY_HUMANITIES), SourceAccessType.PUBLIC_DOMAIN, formats = listOf(BookFormat.EPUB, BookFormat.HTML), status = SourceFunctionalityStatus.FULLY_FUNCTIONAL),
        wikiProvider(client, "wikisource_fr", "Wikisource (Français)", "fr.wikisource.org", "fr", "Wikisource", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES), SourceAccessType.PUBLIC_DOMAIN, formats = listOf(BookFormat.EPUB, BookFormat.HTML), status = SourceFunctionalityStatus.FULLY_FUNCTIONAL),
        wikiProvider(client, "wikisource_de", "Wikisource (Deutsch)", "de.wikisource.org", "de", "Wikisource", LITERATURE_PUBLIC_DOMAIN, setOf(LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES), SourceAccessType.PUBLIC_DOMAIN, formats = listOf(BookFormat.EPUB, BookFormat.HTML), status = SourceFunctionalityStatus.FULLY_FUNCTIONAL),
        wikiProvider(client, "wikisource_es", "Wikisource (Español)", "es.wikisource.org", "es", "Wikisource", LITERATURE_PUBLIC_DOMAIN, setOf(LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES), SourceAccessType.PUBLIC_DOMAIN, formats = listOf(BookFormat.EPUB, BookFormat.HTML), status = SourceFunctionalityStatus.FULLY_FUNCTIONAL),
        wikiProvider(client, "wikibooks_en", "Wikibooks (English)", "en.wikibooks.org", "en", "Wikibooks", ENGLISH_LIBRARIES, setOf(ENGLISH_LIBRARIES, OPEN_TEXTBOOKS, CS_PROGRAMMING, MATH_STATS), status = SourceFunctionalityStatus.SEARCH_ONLY),
        wikiProvider(client, "wikibooks_ar", "ويكي الكتب (العربية)", "ar.wikibooks.org", "ar", "ويكي الكتب", ARABIC_LIBRARIES, setOf(ARABIC_LIBRARIES, OPEN_TEXTBOOKS), status = SourceFunctionalityStatus.SEARCH_ONLY),
        wikiProvider(client, "wikibooks_fr", "Wikilivres (Français)", "fr.wikibooks.org", "fr", "Wikilivres", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, OPEN_TEXTBOOKS), status = SourceFunctionalityStatus.SEARCH_ONLY),
        wikiProvider(client, "wikibooks_de", "Wikibooks (Deutsch)", "de.wikibooks.org", "de", "Wikibooks", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, GENERAL_MULTIDISCIPLINARY), status = SourceFunctionalityStatus.SEARCH_ONLY),
        wikiProvider(client, "wikibooks_es", "Wikilibros (Español)", "es.wikibooks.org", "es", "Wikilibros", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, GENERAL_MULTIDISCIPLINARY), status = SourceFunctionalityStatus.SEARCH_ONLY),
        wikiProvider(client, "wikiversity_en", "Wikiversity (English)", "en.wikiversity.org", "en", "Wikiversity", ENGLISH_LIBRARIES, setOf(ENGLISH_LIBRARIES, OPEN_TEXTBOOKS, SCIENCE_ENGINEERING, MATH_STATS), status = SourceFunctionalityStatus.SEARCH_ONLY),
        wikiProvider(client, "wikiversity_ar", "ويكي الجامعة (العربية)", "ar.wikiversity.org", "ar", "ويكي الجامعة", ARABIC_LIBRARIES, setOf(ARABIC_LIBRARIES, OPEN_TEXTBOOKS), status = SourceFunctionalityStatus.SEARCH_ONLY),
        wikiProvider(client, "wikiversity_fr", "Wikiversité (Français)", "fr.wikiversity.org", "fr", "Wikiversité", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, OPEN_TEXTBOOKS, MATH_STATS), status = SourceFunctionalityStatus.SEARCH_ONLY),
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
    val expansion96Providers = VerifiedSourcesExpansionCatalog.createExpansionProviders(client)
    val expansion300Providers = VerifiedSources300Catalog.createExpansion300Providers(client)
    val expansion400Providers = VerifiedSources400Catalog.createExpansion400Providers(client)
    val mathExpansionProviders = VerifiedSourcesMathCatalog.createMathExpansionProviders(client)

    return coreProviders +
      githubProviders +
      halProviders +
      opdsPublicProviders +
      wikimediaProviders +
      expandedProviders +
      expansion96Providers +
      expansion300Providers +
      expansion400Providers +
      mathExpansionProviders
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
    precomputedUnderstanding: QueryUnderstanding? = null,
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

    val understanding = precomputedUnderstanding ?: QueryUnderstandingEngine.analyze(query)
    val normalizedQuery =
      "${understanding.effectiveQuery} ${understanding.originalQuery} ${query.categoryFilter} ${query.authorFilter}".lowercase().trim()
    val hasArabicScript =
      BookItem.containsArabicScript(normalizedQuery) ||
        query.language == LanguageFilter.ARABIC ||
        understanding.detectedLanguageCode == "ar"
    val isFrenchQuery =
      query.language == LanguageFilter.FRENCH ||
        understanding.detectedLanguageCode == "fr" ||
        FRENCH_QUERY_KEYWORDS.any { it in normalizedQuery }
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
    val isPsychologyQuery = PSYCHOLOGY_QUERY_KEYWORDS.any { it in normalizedQuery }
    val isBioMedQuery = domain == SearchDomain.BIOMED_HEALTH
    val isPhysicsQuery =
      activeCategory == SCIENCE_ENGINEERING ||
        domain == SearchDomain.PHYSICS_ENGINEERING
    val isTextbookQuery =
      activeCategory == OPEN_TEXTBOOKS ||
        intent == QueryIntent.UNIVERSITY_COURSE ||
        TEXTBOOK_QUERY_KEYWORDS.any { it in normalizedQuery }
    val isEducationPolicyQuery =
      activeCategory == HISTORY_HUMANITIES ||
        domain == SearchDomain.HISTORY_HUMANITIES
    val isLiteratureQuery =
      activeCategory == LITERATURE_PUBLIC_DOMAIN ||
        domain == SearchDomain.LITERATURE ||
        domain == SearchDomain.ARABIC_CLASSICAL_LITERATURE
    val isArabicClassicalQuery = domain == SearchDomain.ARABIC_CLASSICAL_LITERATURE
    val isIslamicArabicTextQuery =
      activeCategory == ISLAMIC_HERITAGE ||
        domain == SearchDomain.ISLAMIC_HERITAGE
    val isMaghrebAlgeriaQuery = MAGHREB_QUERY_KEYWORDS.any { it in normalizedQuery }
    val targetLang = query.language.code.takeIf { it.isNotBlank() } ?: understanding.detectedLanguageCode

    fun relevanceScore(provider: BookProvider): Int {
      val d = provider.descriptor
      val id = d.id
      var score = CORE_DEFAULT_WEIGHTS[id] ?: 5

      if (activeCategory != null) {
        if (d.primaryCategory == activeCategory) score += 80 else if (activeCategory in d.categories) score += 45
      }
      when (d.functionalityStatus) {
        SourceFunctionalityStatus.FULLY_FUNCTIONAL -> score += 12
        SourceFunctionalityStatus.RESTRICTED -> score -= 10
        SourceFunctionalityStatus.UNAVAILABLE -> score -= 120
        SourceFunctionalityStatus.SEARCH_ONLY -> Unit
      }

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

      if (isMaghrebAlgeriaQuery) {
        when (id) {
          in MAGHREB_PRIMARY_IDS -> score += 95
          in MAGHREB_SECONDARY_IDS -> score += 45
        }
      }

      if (isArabicClassicalQuery) {
        when (id) {
          in ARABIC_CLASSICAL_PRIMARY_IDS -> score += 95
          in ARABIC_CLASSICAL_SECONDARY_IDS -> score += 45
        }
      } else if (hasArabicScript) {
        when {
          isCodingQuery && id in ARABIC_CODING_IDS -> score += 95
          id in ARABIC_GENERAL_IDS -> score += 55
          id in ARABIC_ACADEMIC_IDS -> score += 35
        }
      }

      if (isIslamicArabicTextQuery && id in ISLAMIC_SOURCE_IDS) {
        score += 100
        if (HADITH_QUERY_KEYWORDS.any { it in normalizedQuery } && id in HADITH_SOURCE_IDS) {
          score += 40
        }
        if (QURAN_TAFSIR_QUERY_KEYWORDS.any { it in normalizedQuery } && id in QURAN_TAFSIR_SOURCE_IDS) {
          score += 40
        }
      }
      if (isFrenchQuery) {
        when (id) {
          in FRENCH_PRIMARY_IDS -> score += 60
          in FRENCH_SECONDARY_IDS -> score += 45
          in FRENCH_TERTIARY_IDS -> score += 40
        }
      }
      if (isMathQuery) {
        when (id) {
          in MATH_PRIMARY_IDS -> score += 80
          in MATH_SECONDARY_IDS -> score += 50
        }
      }
      if (isCodingQuery) {
        when (id) {
          in CODING_PRIMARY_IDS -> score += 85
          in CODING_SECONDARY_IDS -> score += 50
        }
      }
      if (isPsychologyQuery) {
        when (id) {
          in PSYCH_PRIMARY_IDS -> score += 85
          in PSYCH_SECONDARY_IDS -> score += 45
        }
      }
      if (isBioMedQuery) {
        when (id) {
          in BIOMED_PRIMARY_IDS -> score += 75
          in BIOMED_SECONDARY_IDS -> score += 40
        }
      }
      if (isPhysicsQuery) {
        when (id) {
          in PHYSICS_PRIMARY_IDS -> score += 65
          in PHYSICS_SECONDARY_IDS -> score += 35
        }
      }
      if (isTextbookQuery && !isArabicClassicalQuery && id in TEXTBOOK_BOOST_IDS) {
        score += 55
      }
      if (isEducationPolicyQuery && !isArabicClassicalQuery && id in EDUCATION_POLICY_IDS) {
        score += 55
      }
      if (isLiteratureQuery && !isArabicClassicalQuery && id in LITERATURE_BOOST_IDS) {
        score += 70
      }
      if (intent == QueryIntent.SPECIFIC_BOOK && id in SPECIFIC_BOOK_BOOST_IDS) {
        score += 35
      }
      if (intent == QueryIntent.AUTHOR && id in AUTHOR_BOOST_IDS) {
        score += 45
      }

      return score
    }

    return enabled
      .map { it to relevanceScore(it) }
      .sortedByDescending { it.second }
      .take(limit)
      .map { it.first }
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
    formats: List<BookFormat> = listOf(BookFormat.EPUB, BookFormat.PDF, BookFormat.HTML),
    status: SourceFunctionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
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
              supportedFormats = formats,
              accessType = accessType,
              functionalityStatus = status,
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
    formats: List<BookFormat> = listOf(BookFormat.HTML),
    status: SourceFunctionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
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
