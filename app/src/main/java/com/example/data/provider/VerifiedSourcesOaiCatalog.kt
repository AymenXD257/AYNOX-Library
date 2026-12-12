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
import com.example.core.model.SourceFunctionalityStatus.UNAVAILABLE
import okhttp3.OkHttpClient

/**
 * 40 verified unique OAI-PMH 2.0 university and subject repositories expanding AYNOX-Library
 * across Algerian/Arab universities, Francophone theses, European/North American institutions,
 * and specialized mathematics, physics, philosophy, psychology, and humanities collections.
 */
internal object VerifiedSourcesOaiCatalog {

  fun createOaiExpansionProviders(client: OkHttpClient): List<BookProvider> =
    listOf(
      // Algerian & Arab Universities (4)
      oai(client, "biskra_dz_oai", "Univ. Biskra • DSpace (DZ)", "https://archives.univ-biskra.dz/oai/request", "Université Mohamed Khider Biskra theses, books & engineering archive", listOf("ar", "fr", "en"), "Algerian Theses", "ar", ARABIC_LIBRARIES, setOf(ARABIC_LIBRARIES, FRENCH_LIBRARIES, ACADEMIC_RESEARCH, SCIENCE_ENGINEERING), "https://archives.univ-biskra.dz", SEARCH_ONLY),
      oai(client, "ouargla_dz_oai", "Univ. Ouargla • DSpace (DZ)", "https://dspace.univ-ouargla.dz/oai/request", "Université Kasdi Merbah Ouargla open theses & Saharan/Arabic research", listOf("ar", "fr", "en"), "Algerian Theses", "ar", ARABIC_LIBRARIES, setOf(ARABIC_LIBRARIES, FRENCH_LIBRARIES, ACADEMIC_RESEARCH, ISLAMIC_HERITAGE), "https://dspace.univ-ouargla.dz", SEARCH_ONLY),
      oai(client, "aucegypt_oai", "AUC Egypt • Fount Knowledge", "https://fount.aucegypt.edu/do/oai/", "American University in Cairo scholarship, Middle East history & Arabic studies", listOf("en", "ar"), "Middle East Studies", "en", ARABIC_LIBRARIES, setOf(ARABIC_LIBRARIES, HISTORY_HUMANITIES, ACADEMIC_RESEARCH, ENGLISH_LIBRARIES), "https://fount.aucegypt.edu", SEARCH_ONLY),
      oai(client, "uaeu_scholarworks_oai", "UAEU • ScholarWorks (UAE)", "https://scholarworks.uaeu.ac.ae/do/oai/", "United Arab Emirates University dissertations & scientific PDFs", listOf("en", "ar"), "UAEU Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, ARABIC_LIBRARIES, SCIENCE_ENGINEERING), "https://scholarworks.uaeu.ac.ae", FULLY_FUNCTIONAL),

      // French & Francophone PDF-Rich Repositories (6)
      oai(client, "dumas_oai", "DUMAS • Mémoires Français", "https://api.archives-ouvertes.fr/oai/dumas", "CNRS/CCSD French Master theses across sciences, humanities & psychology", listOf("fr", "en"), "Master Theses", "fr", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, ACADEMIC_RESEARCH, HISTORY_HUMANITIES), "https://dumas.ccsd.cnrs.fr", FULLY_FUNCTIONAL),
      oai(client, "uqam_oai", "UQAM • Archipel (Montréal)", "https://archipel.uqam.ca/cgi/oai2", "Université du Québec à Montréal open theses & books (FR)", listOf("fr", "en"), "Francophone Research", "fr", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, ACADEMIC_RESEARCH, HISTORY_HUMANITIES, MATH_STATS), "https://archipel.uqam.ca", FULLY_FUNCTIONAL),
      oai(client, "ets_mtl_oai", "ÉTS Montréal • Espace ÉTS", "https://espace.etsmtl.ca/cgi/oai2", "École de technologie supérieure engineering, CS & AI theses (FR/EN)", listOf("fr", "en"), "Engineering", "fr", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, CS_PROGRAMMING, FRENCH_LIBRARIES, ACADEMIC_RESEARCH), "https://espace.etsmtl.ca", FULLY_FUNCTIONAL),
      oai(client, "uottawa_ruor_oai", "uOttawa • uO Research", "https://ruor.uottawa.ca/server/oai/request", "University of Ottawa bilingual English/French open scholarship", listOf("en", "fr"), "Bilingual Research", "en", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, ENGLISH_LIBRARIES, ACADEMIC_RESEARCH), "https://ruor.uottawa.ca", FULLY_FUNCTIONAL),
      oai(client, "liege_orbi_oai", "Univ. Liège • ORBi", "https://orbi.uliege.be/oai/request", "Université de Liège Belgian open-access publications & monographs", listOf("fr", "en"), "Belgian Scholarship", "fr", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, ACADEMIC_RESEARCH, SCIENCE_ENGINEERING), "https://orbi.uliege.be", FULLY_FUNCTIONAL),
      oai(client, "epfl_oai", "EPFL • Infoscience (Lausanne)", "https://infoscience.epfl.ch/oai2d", "École Polytechnique Fédérale de Lausanne CS, math & physics archive", listOf("en", "fr"), "EPFL Engineering", "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, CS_PROGRAMMING, MATH_STATS, FRENCH_LIBRARIES, ACADEMIC_RESEARCH), "https://infoscience.epfl.ch", UNAVAILABLE),

      // Subject & International PDF-Rich Universities (22)
      oai(client, "philsci_oai", "PhilSci Archive • Physics & Phil", "https://philsci-archive.pitt.edu/cgi/oai2", "University of Pittsburgh archive for philosophy of science & physics", listOf("en"), "Philosophy of Science", "en", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, SCIENCE_ENGINEERING, ACADEMIC_RESEARCH), "https://philsci-archive.pitt.edu", FULLY_FUNCTIONAL),
      oai(client, "mpra_oai", "MPRA • Munich Research Archive", "https://mpra.ub.uni-muenchen.de/cgi/oai2", "Munich Personal RePEc Archive for econometrics, statistics & math", listOf("en", "fr", "de"), "Statistics & Economics", "en", MATH_STATS, setOf(MATH_STATS, ACADEMIC_RESEARCH, HISTORY_HUMANITIES), "https://mpra.ub.uni-muenchen.de", FULLY_FUNCTIONAL),
      oai(client, "yale_elischolar_oai", "Yale • EliScholar Open", "https://elischolar.library.yale.edu/do/oai/", "Yale University Library open journals, books & monographs", listOf("en"), "Yale Scholarship", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, ENGLISH_LIBRARIES, HISTORY_HUMANITIES), "https://elischolar.library.yale.edu", FULLY_FUNCTIONAL),
      oai(client, "duke_law_oai", "Duke Law • Scholarship", "https://scholarship.law.duke.edu/do/oai/", "Duke University School of Law open-access treatises & articles", listOf("en"), "Law & Policy", "en", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, ACADEMIC_RESEARCH, ENGLISH_LIBRARIES), "https://scholarship.law.duke.edu", FULLY_FUNCTIONAL),
      oai(client, "upenn_ds7_oai", "UPenn • ScholarlyCommons", "https://repository.upenn.edu/server/oai/request", "University of Pennsylvania open books, working papers & theses", listOf("en"), "UPenn Scholarship", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, ENGLISH_LIBRARIES, SCIENCE_ENGINEERING), "https://repository.upenn.edu", FULLY_FUNCTIONAL),
      oai(client, "sfu_summit_oai", "SFU • Summit Repository", "https://summit.sfu.ca/oai/request", "Simon Fraser University open theses, datasets & publications", listOf("en"), "SFU Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, CS_PROGRAMMING, ENGLISH_LIBRARIES), "https://summit.sfu.ca", FULLY_FUNCTIONAL),
      oai(client, "toronto_ds7_oai", "Univ. Toronto • TSpace", "https://tspace.library.utoronto.ca/server/oai/request", "University of Toronto scholarly archive & dissertations", listOf("en", "fr"), "Toronto Scholarship", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, SCIENCE_ENGINEERING, ENGLISH_LIBRARIES), "https://tspace.library.utoronto.ca", FULLY_FUNCTIONAL),
      oai(client, "lse_oai", "LSE Research Online", "https://eprints.lse.ac.uk/cgi/oai2", "London School of Economics open social science & psychology works", listOf("en"), "Social Sciences", "en", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, ACADEMIC_RESEARCH, ENGLISH_LIBRARIES), "https://eprints.lse.ac.uk", FULLY_FUNCTIONAL),
      oai(client, "glasgow_enlighten_oai", "Univ. Glasgow • Enlighten", "https://eprints.gla.ac.uk/cgi/oai2", "University of Glasgow open research & humanities monographs", listOf("en"), "Glasgow Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, ENGLISH_LIBRARIES, SCIENCE_ENGINEERING), "https://eprints.gla.ac.uk", FULLY_FUNCTIONAL),
      oai(client, "durham_oai", "Durham Univ. • e-Theses", "https://etheses.dur.ac.uk/cgi/oai2", "Durham University open doctoral theses & Islamic/Middle East studies", listOf("en", "ar"), "Durham Theses", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, HISTORY_HUMANITIES, ISLAMIC_HERITAGE, ENGLISH_LIBRARIES), "https://etheses.dur.ac.uk", FULLY_FUNCTIONAL),
      oai(client, "southampton_oai", "Univ. Southampton • ePrints", "https://eprints.soton.ac.uk/cgi/oai2", "University of Southampton CS, web science & engineering archive", listOf("en"), "Computer Science", "en", CS_PROGRAMMING, setOf(CS_PROGRAMMING, SCIENCE_ENGINEERING, ACADEMIC_RESEARCH, ENGLISH_LIBRARIES), "https://eprints.soton.ac.uk", FULLY_FUNCTIONAL),
      oai(client, "leeds_oai", "White Rose • Leeds/Sheffield/York", "https://eprints.whiterose.ac.uk/cgi/oai2", "White Rose consortium open research PDFs (Leeds, Sheffield, York)", listOf("en"), "UK Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, SCIENCE_ENGINEERING, ENGLISH_LIBRARIES), "https://eprints.whiterose.ac.uk", FULLY_FUNCTIONAL),
      oai(client, "birmingham_oai", "Univ. Birmingham • eTheses", "https://etheses.bham.ac.uk/cgi/oai2", "University of Birmingham open doctoral dissertations", listOf("en"), "Birmingham Theses", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, HISTORY_HUMANITIES, ENGLISH_LIBRARIES), "https://etheses.bham.ac.uk", FULLY_FUNCTIONAL),
      oai(client, "lancaster_oai", "Lancaster Univ. • Pure", "https://eprints.lancs.ac.uk/cgi/oai2", "Lancaster University open linguistics, psychology & science PDFs", listOf("en"), "Lancaster Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, ENGLISH_LIBRARIES, HISTORY_HUMANITIES), "https://eprints.lancs.ac.uk", FULLY_FUNCTIONAL),
      oai(client, "manchester_oai", "Univ. Manchester • Pure", "https://pure.manchester.ac.uk/ws/oai", "University of Manchester open-access research & monographs", listOf("en"), "Manchester Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, SCIENCE_ENGINEERING, ENGLISH_LIBRARIES), "https://pure.manchester.ac.uk", FULLY_FUNCTIONAL),
      oai(client, "helsinki_ds7_oai", "Univ. Helsinki • HELDA", "https://helda.helsinki.fi/server/oai/request", "University of Helsinki digital repository for theses & open books", listOf("en"), "Helsinki Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, SCIENCE_ENGINEERING, GENERAL_MULTIDISCIPLINARY), "https://helda.helsinki.fi", FULLY_FUNCTIONAL),
      oai(client, "lmu_epub_oai", "LMU Munich • Open Books", "https://epub.ub.uni-muenchen.de/cgi/oai2", "Ludwig-Maximilians-Universität Munich open books & monographs", listOf("de", "en"), "LMU Books", "de", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, HISTORY_HUMANITIES, MATH_STATS), "https://epub.ub.uni-muenchen.de", FULLY_FUNCTIONAL),
      oai(client, "unibo_ams_oai", "Univ. Bologna • AMS Acta", "https://amsacta.unibo.it/cgi/oai2", "University of Bologna open books, physics & engineering works", listOf("en"), "Bologna Research", "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, ACADEMIC_RESEARCH, HISTORY_HUMANITIES), "https://amsacta.unibo.it", FULLY_FUNCTIONAL),
      oai(client, "rug_pure_oai", "Univ. Groningen • Pure", "https://pure.rug.nl/ws/oai", "University of Groningen open dissertations & science papers", listOf("en"), "Groningen Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, SCIENCE_ENGINEERING, ENGLISH_LIBRARIES), "https://pure.rug.nl", FULLY_FUNCTIONAL),
      oai(client, "leiden_oai", "Leiden Univ. • Scholarly", "https://scholarlypublications.universiteitleiden.nl/oai2", "Leiden University humanities, Arabic manuscripts & science works", listOf("en", "ar"), "Leiden Research", "en", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, ARABIC_LIBRARIES, ACADEMIC_RESEARCH), "https://scholarlypublications.universiteitleiden.nl", FULLY_FUNCTIONAL),
      oai(client, "upc_barcelona_oai", "UPC Barcelona • UPCommons", "https://upcommons.upc.edu/oai/request", "Universitat Politècnica de Catalunya engineering, math & CS archive", listOf("en", "es"), "Polytechnic Research", "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, MATH_STATS, CS_PROGRAMMING, ACADEMIC_RESEARCH), "https://upcommons.upc.edu", FULLY_FUNCTIONAL),
      oai(client, "auckland_ds7_oai", "Univ. Auckland • ResearchSpace", "https://researchspace.auckland.ac.nz/server/oai/request", "University of Auckland open theses & computer science technical reports", listOf("en"), "Auckland Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, CS_PROGRAMMING, ENGLISH_LIBRARIES), "https://researchspace.auckland.ac.nz", FULLY_FUNCTIONAL),

      // High-Value Subject Catalog OAI-PMH (8 SEARCH_ONLY)
      oai(client, "iacr_eprint_oai", "IACR • Cryptology ePrint", "https://eprint.iacr.org/oai", "International Association for Cryptologic Research preprints", listOf("en"), "Cryptography", "en", CS_PROGRAMMING, setOf(CS_PROGRAMMING, MATH_STATS, ACADEMIC_RESEARCH), "https://eprint.iacr.org", SEARCH_ONLY),
      oai(client, "ssoar_oai", "SSOAR • Psychology & Social", "https://www.ssoar.info/OAIHandler/request", "Social Science Open Access Repository for psychology & education", listOf("en", "de"), "Psychology & Social Science", "en", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, ACADEMIC_RESEARCH, OPEN_TEXTBOOKS), "https://www.ssoar.info", SEARCH_ONLY),
      oai(client, "philpapers_oai", "PhilPapers • Philosophy Index", "https://philpapers.org/oai.pl", "Global bibliography and open archive for philosophy & logic", listOf("en", "fr", "de"), "Philosophy", "en", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, ACADEMIC_RESEARCH, ENGLISH_LIBRARIES), "https://philpapers.org", SEARCH_ONLY),
      oai(client, "econstor_oai", "EconStor • Economics & Stats", "https://www.econstor.eu/oai/request", "ZBW Leibniz open-access books & working papers in economics/stats", listOf("en", "de"), "Economics & Statistics", "en", MATH_STATS, setOf(MATH_STATS, ACADEMIC_RESEARCH, GENERAL_MULTIDISCIPLINARY), "https://www.econstor.eu", SEARCH_ONLY),
      oai(client, "intechopen_oai", "IntechOpen • Open Science Books", "https://www.intechopen.com/oai", "Peer-reviewed open-access STEM & engineering book chapters", listOf("en"), "Engineering Books", "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, OPEN_TEXTBOOKS, CS_PROGRAMMING), "https://www.intechopen.com", SEARCH_ONLY),
      oai(client, "bhl_oai", "Biodiversity Heritage Library", "https://www.biodiversitylibrary.org/oai", "Digitized natural history, botany & biology books", listOf("en", "fr", "de", "es"), "Natural History", "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, HISTORY_HUMANITIES, LITERATURE_PUBLIC_DOMAIN), "https://www.biodiversitylibrary.org", SEARCH_ONLY),
      oai(client, "eth_zurich_oai", "ETH Zurich • Research Collection", "https://www.research-collection.ethz.ch/oai/request", "ETH Zurich mathematics, physics, CS & engineering archive", listOf("en", "de", "fr"), "ETH Zurich STEM", "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, MATH_STATS, CS_PROGRAMMING, ACADEMIC_RESEARCH), "https://www.research-collection.ethz.ch", SEARCH_ONLY),
      oai(client, "erara_oai", "e-rara • Swiss Rare Books", "https://www.e-rara.ch/oai", "Digitized historical books & classic scientific prints (15th–20th c.)", listOf("fr", "de", "en"), "Rare Books", "fr", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, LITERATURE_PUBLIC_DOMAIN, FRENCH_LIBRARIES), "https://www.e-rara.ch", SEARCH_ONLY),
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
    status: SourceFunctionalityStatus,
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
}
