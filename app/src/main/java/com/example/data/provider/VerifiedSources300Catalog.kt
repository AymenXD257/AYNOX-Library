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
 * Registers 100 additional unique, live-verified library sources bringing AYNOX-Library
 * from 200 to 300 total sources across Islamic heritage, multilingual Wikimedia texts,
 * Francophone/Canadian OAI-PMH universities, GitHub STEM textbooks, and global R1/EU/US repositories.
 */
internal object VerifiedSources300Catalog {

  fun createExpansion300Providers(client: OkHttpClient): List<BookProvider> =
    restAndIslamicProviders(client) +
      wikimedia300Providers(client) +
      francophoneAndCanadianOai(client) +
      githubStemProviders(client) +
      globalAndEuropeanOai(client) +
      usUniversityOai(client)

  private fun restAndIslamicProviders(client: OkHttpClient): List<BookProvider> =
    listOf(
      rest(client, "hadith_bukhari_json", "Sahih al-Bukhari • صحيح البخاري", "https://cdn.jsdelivr.net/gh/AhmedBaset/hadith-json@main/db/by_book/the_9_books/bukhari.json", ExpansionRestKind.HADITH_JSON_BOOK, "Complete Sahih al-Bukhari bilingual Arabic & English Hadith corpus", listOf("ar", "en"), listOf(BookFormat.HTML), SourceAccessType.PUBLIC_DOMAIN, SEARCH_ONLY, "https://github.com/AhmedBaset/hadith-json", ISLAMIC_HERITAGE, setOf(ISLAMIC_HERITAGE, ARABIC_LIBRARIES, HISTORY_HUMANITIES), defaultLang = "ar"),
      rest(client, "hadith_muslim_json", "Sahih Muslim • صحيح مسلم", "https://cdn.jsdelivr.net/gh/AhmedBaset/hadith-json@main/db/by_book/the_9_books/muslim.json", ExpansionRestKind.HADITH_JSON_BOOK, "Complete Sahih Muslim bilingual Arabic & English Hadith corpus", listOf("ar", "en"), listOf(BookFormat.HTML), SourceAccessType.PUBLIC_DOMAIN, SEARCH_ONLY, "https://cdn.jsdelivr.net/gh/AhmedBaset/hadith-json/blob/main/db/by_book/the_9_books/muslim.json", ISLAMIC_HERITAGE, setOf(ISLAMIC_HERITAGE, ARABIC_LIBRARIES, HISTORY_HUMANITIES), defaultLang = "ar"),
      rest(client, "mp3quran_tafsir_json", "MP3Quran Tafsir • تفسير الطبري", "https://www.mp3quran.net/api/v3/tafsir?language=ar", ExpansionRestKind.MP3QURAN_TAFSIR, "Verified classical Quran Tafsir index in Arabic (Al-Tabari)", listOf("ar"), listOf(BookFormat.HTML), SourceAccessType.FREE, SEARCH_ONLY, "https://www.mp3quran.net/ar/tafsir", ISLAMIC_HERITAGE, setOf(ISLAMIC_HERITAGE, ARABIC_LIBRARIES), defaultLang = "ar"),
      rest(client, "quran_simple_cdn", "Quran Text Corpus • القرآن الكريم", "https://cdn.jsdelivr.net/npm/quran-json@3.1.2/dist/quran.json", ExpansionRestKind.QURAN_SIMPLE_JSON, "Complete 114-surah verified Arabic Quran text JSON corpus", listOf("ar", "en"), listOf(BookFormat.HTML), SourceAccessType.PUBLIC_DOMAIN, SEARCH_ONLY, "https://www.npmjs.com/package/quran-json", ISLAMIC_HERITAGE, setOf(ISLAMIC_HERITAGE, ARABIC_LIBRARIES), defaultLang = "ar"),
      rest(client, "iep_philosophy_wp", "Internet Encyclopedia of Philosophy", "https://iep.utm.edu/wp-json/wp/v2/posts", ExpansionRestKind.WP_JSON_POSTS, "Peer-reviewed academic philosophy, logic & ethics encyclopedia", listOf("en"), listOf(BookFormat.HTML), SourceAccessType.OPEN_ACCESS, SEARCH_ONLY, "https://iep.utm.edu", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, OPEN_TEXTBOOKS, ENGLISH_LIBRARIES), defaultLang = "en"),
      rest(client, "sep_stanford_rss", "Stanford Encyclopedia of Philosophy", "https://plato.stanford.edu/rss/sep.xml", ExpansionRestKind.PMLR_RSS, "Stanford University authoritative philosophy & logic reference", listOf("en"), listOf(BookFormat.HTML), SourceAccessType.OPEN_ACCESS, SEARCH_ONLY, "https://plato.stanford.edu", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, ENGLISH_LIBRARIES, ACADEMIC_RESEARCH), defaultLang = "en"),
      oai(client, "zu_uae_scholars_oai", "Zayed Univ. • ZU Scholars (UAE)", "https://zuscholars.zu.ac.ae/do/oai/", "Zayed University open theses, education, CS & Middle East books", listOf("en", "ar"), "UAE Scholarship", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, ARABIC_LIBRARIES, ENGLISH_LIBRARIES, OPEN_TEXTBOOKS), "https://zuscholars.zu.ac.ae", FULLY_FUNCTIONAL),
    )

  private fun wikimedia300Providers(client: OkHttpClient): List<BookProvider> =
    listOf(
      wiki(client, "wikisource_ru", "Wikisource (Русский)", "ru.wikisource.org", "ru", "Викитека", LITERATURE_PUBLIC_DOMAIN, setOf(LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES), SourceAccessType.PUBLIC_DOMAIN, FULLY_FUNCTIONAL, listOf(BookFormat.EPUB, BookFormat.HTML)),
      wiki(client, "wikisource_fa", "ویکی‌نبشته (فارسی)", "fa.wikisource.org", "fa", "ویکی‌نبشته", LITERATURE_PUBLIC_DOMAIN, setOf(LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES, ISLAMIC_HERITAGE), SourceAccessType.PUBLIC_DOMAIN, FULLY_FUNCTIONAL, listOf(BookFormat.EPUB, BookFormat.HTML)),
      wiki(client, "wikisource_he", "ויקיטקסט (Hebrew)", "he.wikisource.org", "he", "ויקיטקסט", LITERATURE_PUBLIC_DOMAIN, setOf(LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES), SourceAccessType.PUBLIC_DOMAIN, FULLY_FUNCTIONAL, listOf(BookFormat.EPUB, BookFormat.HTML)),
      wiki(client, "wikisource_tr", "Vikikaynak (Türkçe)", "tr.wikisource.org", "tr", "Vikikaynak", LITERATURE_PUBLIC_DOMAIN, setOf(LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES, ISLAMIC_HERITAGE), SourceAccessType.PUBLIC_DOMAIN, FULLY_FUNCTIONAL, listOf(BookFormat.EPUB, BookFormat.HTML)),
      wiki(client, "wikisource_zh", "维基文库 (中文)", "zh.wikisource.org", "zh", "维基文库", LITERATURE_PUBLIC_DOMAIN, setOf(LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES), SourceAccessType.PUBLIC_DOMAIN, FULLY_FUNCTIONAL, listOf(BookFormat.EPUB, BookFormat.HTML)),
      wiki(client, "wikisource_pl", "Wikiźródła (Polski)", "pl.wikisource.org", "pl", "Wikiźródła", LITERATURE_PUBLIC_DOMAIN, setOf(LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES), SourceAccessType.PUBLIC_DOMAIN, FULLY_FUNCTIONAL, listOf(BookFormat.EPUB, BookFormat.HTML)),
      wiki(client, "wikisource_el", "Βικιθήκη (Ελληνικά)", "el.wikisource.org", "el", "Βικιθήκη", LITERATURE_PUBLIC_DOMAIN, setOf(LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES), SourceAccessType.PUBLIC_DOMAIN, FULLY_FUNCTIONAL, listOf(BookFormat.EPUB, BookFormat.HTML)),
      wiki(client, "wikibooks_it", "Wikibooks (Italiano)", "it.wikibooks.org", "it", "Wikibooks", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, GENERAL_MULTIDISCIPLINARY), SourceAccessType.OPEN_ACCESS, SEARCH_ONLY),
      wiki(client, "wikibooks_ru", "Викиучебник (Русский)", "ru.wikibooks.org", "ru", "Викиучебник", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, MATH_STATS, CS_PROGRAMMING), SourceAccessType.OPEN_ACCESS, SEARCH_ONLY),
      wiki(client, "wikiversity_es", "Wikiversidad (Español)", "es.wikiversity.org", "es", "Wikiversidad", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, MATH_STATS, SCIENCE_ENGINEERING), SourceAccessType.OPEN_ACCESS, SEARCH_ONLY),
      wiki(client, "wikiquote_en", "Wikiquote (English)", "en.wikiquote.org", "en", "Wikiquote", ENGLISH_LIBRARIES, setOf(ENGLISH_LIBRARIES, LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES), SourceAccessType.OPEN_ACCESS, SEARCH_ONLY),
      wiki(client, "wikiquote_ar", "ويكي الاقتباس (العربية)", "ar.wikiquote.org", "ar", "ويكي الاقتباس", ARABIC_LIBRARIES, setOf(ARABIC_LIBRARIES, LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES), SourceAccessType.OPEN_ACCESS, SEARCH_ONLY),
      wiki(client, "wikiquote_fr", "Wikiquote (Français)", "fr.wikiquote.org", "fr", "Wikiquote", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, LITERATURE_PUBLIC_DOMAIN, HISTORY_HUMANITIES), SourceAccessType.OPEN_ACCESS, SEARCH_ONLY),
    )

  private fun francophoneAndCanadianOai(client: OkHttpClient): List<BookProvider> =
    listOf(
      oai(client, "umontreal_papyrus_oai", "Univ. Montréal • Papyrus", "https://papyrus.bib.umontreal.ca/server/oai/request", "Université de Montréal open theses, psychology, law & science (FR/EN)", listOf("fr", "en"), "Montréal Theses", "fr", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, ACADEMIC_RESEARCH, MATH_STATS, CS_PROGRAMMING), "https://papyrus.bib.umontreal.ca", FULLY_FUNCTIONAL),
      oai(client, "usherbrooke_oai", "Univ. Sherbrooke • Savoirs", "https://savoirs.usherbrooke.ca/server/oai/request", "Université de Sherbrooke Francophone theses & engineering monographs", listOf("fr", "en"), "Sherbrooke Savoirs", "fr", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, ACADEMIC_RESEARCH, SCIENCE_ENGINEERING), "https://savoirs.usherbrooke.ca", FULLY_FUNCTIONAL),
      oai(client, "inrs_espace_oai", "INRS • Espace INRS (Québec)", "https://espace.inrs.ca/cgi/oai2", "Institut national de la recherche scientifique CS, physics & water theses", listOf("fr", "en"), "Applied Science", "fr", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, SCIENCE_ENGINEERING, ACADEMIC_RESEARCH), "https://espace.inrs.ca", FULLY_FUNCTIONAL),
      oai(client, "uqo_di_oai", "UQO • Dépôt Institutionnel", "https://di.uqo.ca/cgi/oai2", "Université du Québec en Outaouais psychology, education & IT theses", listOf("fr", "en"), "Education & Psychology", "fr", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, OPEN_TEXTBOOKS, ACADEMIC_RESEARCH), "https://di.uqo.ca", FULLY_FUNCTIONAL),
      oai(client, "concordia_spectrum_oai", "Concordia • Spectrum Archive", "https://spectrum.library.concordia.ca/cgi/oai2", "Concordia University Montréal engineering, CS & humanities theses", listOf("en", "fr"), "Concordia Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, ENGLISH_LIBRARIES, FRENCH_LIBRARIES, CS_PROGRAMMING), "https://spectrum.library.concordia.ca", FULLY_FUNCTIONAL),
      oai(client, "teluq_rlibre_oai", "TÉLUQ • R-Libre Open Archive", "https://r-libre.teluq.ca/cgi/oai2", "Université TÉLUQ open distance-learning textbooks, CS & education", listOf("fr", "en"), "Distance Education", "fr", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, OPEN_TEXTBOOKS, CS_PROGRAMMING), "https://r-libre.teluq.ca", FULLY_FUNCTIONAL),
      oai(client, "enap_espace_oai", "ENAP • Espace Public (FR)", "https://espace.enap.ca/cgi/oai2", "École nationale d'administration publique governance, history & policy", listOf("fr", "en"), "Public Policy", "fr", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, HISTORY_HUMANITIES, ACADEMIC_RESEARCH), "https://espace.enap.ca", FULLY_FUNCTIONAL),
      oai(client, "uqar_semaphore_oai", "UQAR • Sémaphore (Québec)", "https://semaphore.uqar.ca/cgi/oai2", "Université du Québec à Rimouski oceanography, engineering & theses", listOf("fr", "en"), "Marine & Earth Science", "fr", FRENCH_LIBRARIES, setOf(FRENCH_LIBRARIES, SCIENCE_ENGINEERING, ACADEMIC_RESEARCH), "https://semaphore.uqar.ca", FULLY_FUNCTIONAL),
      oai(client, "yorku_yorkspace_oai", "York Univ. • YorkSpace (CA)", "https://yorkspace.library.yorku.ca/server/oai/request", "York University bilingual psychology, math, humanities & dissertations", listOf("en", "fr"), "York Scholarship", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, ENGLISH_LIBRARIES, HISTORY_HUMANITIES), "https://yorkspace.library.yorku.ca", FULLY_FUNCTIONAL),
      oai(client, "saint_marys_oai", "Saint Mary's Univ. • Library2", "https://library2.smu.ca/oai/request", "Saint Mary's University astronomy, business & humanities theses", listOf("en", "fr"), "SMU Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, ENGLISH_LIBRARIES, SCIENCE_ENGINEERING), "https://library2.smu.ca", FULLY_FUNCTIONAL),
    )

  private fun githubStemProviders(client: OkHttpClient): List<BookProvider> =
    listOf(
      treePdf(client, "gh_think_os", "Think OS (Allen Downey PDF)", "AllenDowney", "ThinkOS", "master", "Operating systems, C memory & concurrency textbook (PDF)", "Operating Systems", "en", CS_PROGRAMMING, setOf(CS_PROGRAMMING, OPEN_TEXTBOOKS, ENGLISH_LIBRARIES)),
      treePdf(client, "gh_think_bayes2", "Think Bayes 2 (Allen Downey)", "AllenDowney", "ThinkBayes2", "master", "Bayesian statistics & computational probability in Python (PDF)", "Bayesian Statistics", "en", MATH_STATS, setOf(MATH_STATS, CS_PROGRAMMING, OPEN_TEXTBOOKS)),
      treePdf(client, "gh_think_dsp", "Think DSP (Signal Processing)", "AllenDowney", "ThinkDSP", "master", "Digital signal processing, Fourier transforms & filtering (PDF)", "Signal Processing", "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, MATH_STATS, CS_PROGRAMMING, OPEN_TEXTBOOKS)),
      treePdf(client, "gh_think_complexity2", "Think Complexity 2 (Allen Downey)", "AllenDowney", "ThinkComplexity2", "master", "Graphs, cellular automata & algorithmic complexity science (PDF)", "Algorithms & Complexity", "en", CS_PROGRAMMING, setOf(CS_PROGRAMMING, MATH_STATS, OPEN_TEXTBOOKS)),
      treePdf(client, "gh_sicp_pdf", "SICP • Structure & Interpretation PDF", "sarabander", "sicp-pdf", "master", "MIT classic Structure and Interpretation of Computer Programs (PDF)", "Computer Science", "en", CS_PROGRAMMING, setOf(CS_PROGRAMMING, OPEN_TEXTBOOKS, ENGLISH_LIBRARIES)),
      md(client, "gh_fastbook", "Fastbook • Deep Learning for Coders", "https://raw.githubusercontent.com/fastai/fastbook/master/README.md", "https://github.com/fastai/fastbook", "fast.ai practical deep learning & PyTorch open book", "Deep Learning", CS_PROGRAMMING, setOf(CS_PROGRAMMING, OPEN_TEXTBOOKS, MATH_STATS)),
      md(client, "gh_jakevdp_pds", "Python Data Science Handbook", "https://raw.githubusercontent.com/jakevdp/PythonDataScienceHandbook/master/README.md", "https://github.com/jakevdp/PythonDataScienceHandbook", "Jake VanderPlas NumPy, Pandas, Matplotlib & Scikit-Learn book", "Data Science", CS_PROGRAMMING, setOf(CS_PROGRAMMING, MATH_STATS, OPEN_TEXTBOOKS)),
      md(client, "gh_bayes_hackers", "Bayesian Methods for Hackers", "https://raw.githubusercontent.com/CamDavidsonPilon/Probabilistic-Programming-and-Bayesian-Methods-for-Hackers/master/README.md", "https://github.com/CamDavidsonPilon/Probabilistic-Programming-and-Bayesian-Methods-for-Hackers", "Computational Bayesian inference & probabilistic programming book", "Bayesian Statistics", MATH_STATS, setOf(MATH_STATS, CS_PROGRAMMING, OPEN_TEXTBOOKS)),
      md(client, "gh_rougier_sciviz", "Scientific Visualization • Python", "https://raw.githubusercontent.com/rougier/scientific-visualization-book/master/README.md", "https://github.com/rougier/scientific-visualization-book", "Nicolas Rougier open textbook on Matplotlib scientific graphics", "Scientific Computing", CS_PROGRAMMING, setOf(CS_PROGRAMMING, MATH_STATS, SCIENCE_ENGINEERING)),
      md(client, "gh_system_design", "System Design Primer (CS)", "https://raw.githubusercontent.com/donnemartin/system-design-primer/master/README.md", "https://github.com/donnemartin/system-design-primer", "Scalable distributed systems architecture & engineering handbook", "Software Architecture", CS_PROGRAMMING, setOf(CS_PROGRAMMING, OPEN_TEXTBOOKS)),
      md(client, "gh_coding_interview", "Coding Interview University (CS)", "https://raw.githubusercontent.com/jwasham/coding-interview-university/main/README.md", "https://github.com/jwasham/coding-interview-university", "Complete self-study CS algorithms, graphs & systems curriculum", "Algorithms", CS_PROGRAMMING, setOf(CS_PROGRAMMING, OPEN_TEXTBOOKS)),
      md(client, "gh_ossu_math", "OSSU Mathematics Curriculum", "https://raw.githubusercontent.com/ossu/math/master/README.md", "https://github.com/ossu/math", "Open Source Society University calculus, linear algebra & proof textbooks", "Mathematics", MATH_STATS, setOf(MATH_STATS, OPEN_TEXTBOOKS, ENGLISH_LIBRARIES)),
      md(client, "gh_ossu_bioinfo", "OSSU Bioinformatics Curriculum", "https://raw.githubusercontent.com/ossu/bioinformatics/master/README.md", "https://github.com/ossu/bioinformatics", "Open computational biology, genomics & statistics courses", "Bioinformatics", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, CS_PROGRAMMING, OPEN_TEXTBOOKS)),
      md(client, "gh_mikeroyal_ml", "Machine Learning Open Guide", "https://raw.githubusercontent.com/mikeroyal/Machine-Learning-Guide/main/README.md", "https://github.com/mikeroyal/Machine-Learning-Guide", "Curated open ML, linear algebra, optimization & LLM textbooks", "Machine Learning", CS_PROGRAMMING, setOf(CS_PROGRAMMING, MATH_STATS, OPEN_TEXTBOOKS)),
      md(client, "gh_probml_book", "Probabilistic Machine Learning (Kevin Murphy)", "https://raw.githubusercontent.com/probml/pml-book/main/README.md", "https://github.com/probml/pml-book", "Kevin Murphy Probabilistic Machine Learning Vol 1 & Vol 2 open books", "Machine Learning & Math", MATH_STATS, setOf(MATH_STATS, CS_PROGRAMMING, OPEN_TEXTBOOKS, ACADEMIC_RESEARCH)),
      md(client, "gh_kalman_filters", "Kalman & Bayesian Filters in Python", "https://raw.githubusercontent.com/rlabbe/Kalman-and-Bayesian-Filters-in-Python/master/README.md", "https://github.com/rlabbe/Kalman-and-Bayesian-Filters-in-Python", "Control theory, signal filtering & linear algebra interactive book", "Control Engineering", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, MATH_STATS, CS_PROGRAMMING)),
      md(client, "gh_stat_rethinking", "Statistical Rethinking 2024", "https://raw.githubusercontent.com/rmcelreath/stat_rethinking_2024/main/README.md", "https://github.com/rmcelreath/stat_rethinking_2024", "Richard McElreath Bayesian statistics, causal inference & modeling", "Statistics", MATH_STATS, setOf(MATH_STATS, ACADEMIC_RESEARCH, OPEN_TEXTBOOKS)),
      md(client, "gh_mit_6824", "MIT 6.824 Distributed Systems", "https://raw.githubusercontent.com/chaozh/MIT-6.824/master/README.md", "https://github.com/chaozh/MIT-6.824", "Distributed consensus, Raft, MapReduce & systems lecture notes", "Distributed Systems", CS_PROGRAMMING, setOf(CS_PROGRAMMING, OPEN_TEXTBOOKS, ACADEMIC_RESEARCH)),
      md(client, "gh_linux_insides", "Linux Insides (Kernel Book)", "https://raw.githubusercontent.com/0xAX/linux-insides/master/README.md", "https://github.com/0xAX/linux-insides", "Open book exploring Linux kernel booting, memory & scheduling", "Operating Systems", CS_PROGRAMMING, setOf(CS_PROGRAMMING, OPEN_TEXTBOOKS)),
      md(client, "gh_clean_code_py", "Clean Code in Python", "https://raw.githubusercontent.com/zedr/clean-code-python/master/README.md", "https://github.com/zedr/clean-code-python", "Python software engineering design patterns & clean architecture", "Software Engineering", CS_PROGRAMMING, setOf(CS_PROGRAMMING, ENGLISH_LIBRARIES)),
      md(client, "gh_awesome_bioinfo", "Awesome Bioinformatics Books", "https://raw.githubusercontent.com/danielecook/Awesome-Bioinformatics/master/README.md", "https://github.com/danielecook/Awesome-Bioinformatics", "Open-access computational biology, genetics & R/Python resources", "Biology & Bioinformatics", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, ACADEMIC_RESEARCH)),
    )

  private fun globalAndEuropeanOai(client: OkHttpClient): List<BookProvider> =
    listOf(
      oai(client, "columbia_ac_oai", "Columbia Univ. • Academic Commons", "https://academiccommons.columbia.edu/oai", "Columbia University open dissertations, psychology, math & CS works", listOf("en"), "Columbia Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, ENGLISH_LIBRARIES, HISTORY_HUMANITIES), "https://academiccommons.columbia.edu", FULLY_FUNCTIONAL),
      oai(client, "osu_kb_oai", "Ohio State • Knowledge Bank", "https://kb.osu.edu/server/oai/request", "Ohio State University open books, theses & STEM archives", listOf("en"), "OSU Scholarship", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, ENGLISH_LIBRARIES, SCIENCE_ENGINEERING), "https://kb.osu.edu", FULLY_FUNCTIONAL),
      oai(client, "umn_conservancy_oai", "Univ. Minnesota • Conservancy", "https://conservancy.umn.edu/server/oai/request", "University of Minnesota open dissertations & educational monographs", listOf("en"), "Minnesota Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, OPEN_TEXTBOOKS, ENGLISH_LIBRARIES), "https://conservancy.umn.edu", FULLY_FUNCTIONAL),
      oai(client, "ntu_dr_oai", "NTU Singapore • DR-NTU", "https://dr.ntu.edu.sg/oai/request", "Nanyang Technological University AI, CS, engineering & math theses", listOf("en"), "NTU Engineering", "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, CS_PROGRAMMING, ACADEMIC_RESEARCH), "https://dr.ntu.edu.sg", FULLY_FUNCTIONAL),
      oai(client, "nus_scholarbank_oai", "NUS • ScholarBank (Singapore)", "https://scholarbank.nus.edu.sg/oai/request", "National University of Singapore CS, math & humanities theses", listOf("en"), "NUS Scholarship", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, CS_PROGRAMMING, MATH_STATS), "https://scholarbank.nus.edu.sg", FULLY_FUNCTIONAL),
      oai(client, "imperial_spiral_oai", "Imperial College • Spiral (UK)", "https://spiral.imperial.ac.uk/server/oai/request", "Imperial College London physics, computing, medicine & math theses", listOf("en"), "Imperial STEM", "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, CS_PROGRAMMING, MATH_STATS, ENGLISH_LIBRARIES), "https://spiral.imperial.ac.uk", FULLY_FUNCTIONAL),
      oai(client, "utrecht_dspace_oai", "Utrecht Univ. • Theses Archive", "https://studenttheses.uu.nl/server/oai/request", "Utrecht University open science, psychology & humanities theses", listOf("en"), "Utrecht Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, HISTORY_HUMANITIES), "https://studenttheses.uu.nl", FULLY_FUNCTIONAL),
      oai(client, "ugd_mk_oai", "Goce Delčev Univ. • Repository", "https://eprints.ugd.edu.mk/cgi/oai2", "Open European monographs & educational textbooks (ePrints)", listOf("en"), "Open Textbooks", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, OPEN_TEXTBOOKS), "https://eprints.ugd.edu.mk", FULLY_FUNCTIONAL),
      oai(client, "humboldt_edoc_oai", "Humboldt Univ. Berlin • edoc", "https://edoc.hu-berlin.de/server/oai/request", "Humboldt-Universität zu Berlin math, philosophy & history works", listOf("de", "en"), "German Scholarship", "de", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, MATH_STATS, ACADEMIC_RESEARCH), "https://edoc.hu-berlin.de", FULLY_FUNCTIONAL),
      oai(client, "ub_freiburg_oai", "Univ. Freiburg • FreiDok plus", "https://freidok.uni-freiburg.de/oai", "University of Freiburg physics, biology & humanities open monographs", listOf("de", "en"), "Freiburg Research", "de", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, SCIENCE_ENGINEERING, HISTORY_HUMANITIES), "https://freidok.uni-freiburg.de", FULLY_FUNCTIONAL),
      oai(client, "padova_research_oai", "Univ. Padova • Research Archive", "https://www.research.unipd.it/oai/request", "University of Padua mathematics, astronomy, physics & history", listOf("en"), "Padua Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, SCIENCE_ENGINEERING, HISTORY_HUMANITIES), "https://www.research.unipd.it", FULLY_FUNCTIONAL),
      oai(client, "polito_porto_oai", "Politecnico di Torino • PORTO", "https://iris.polito.it/oai/request", "Polytechnic University of Turin engineering, math & CS archive", listOf("en"), "Turin Engineering", "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, MATH_STATS, CS_PROGRAMMING), "https://iris.polito.it", FULLY_FUNCTIONAL),
      oai(client, "polimi_iris_oai", "Politecnico di Milano • IRIS", "https://re.public.polimi.it/oai/request", "Politecnico di Milano open architecture, engineering & CS works", listOf("en"), "Milan Engineering", "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, CS_PROGRAMMING, ACADEMIC_RESEARCH), "https://re.public.polimi.it", FULLY_FUNCTIONAL),
      oai(client, "upm_oa_oai", "UPM Madrid • Archivo Digital", "https://oa.upm.es/cgi/oai2", "Universidad Politécnica de Madrid aerospace, math & CS archive", listOf("es", "en"), "Madrid Polytechnic", "es", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, CS_PROGRAMMING, MATH_STATS), "https://oa.upm.es", FULLY_FUNCTIONAL),
      oai(client, "uct_open_oai", "Univ. Cape Town • OpenUCT", "https://open.uct.ac.za/server/oai/request", "University of Cape Town open textbooks, theses & African studies", listOf("en"), "Open Textbooks", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, OPEN_TEXTBOOKS, ENGLISH_LIBRARIES), "https://open.uct.ac.za", FULLY_FUNCTIONAL),
      oai(client, "dialnet_oai", "Dialnet • Hispanic Open Index", "https://dialnet.unirioja.es/oai/OAIHandler", "University of La Rioja Hispanic humanities, law & science index", listOf("es", "en", "fr"), "Hispanic Scholarship", "es", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, ACADEMIC_RESEARCH, GENERAL_MULTIDISCIPLINARY), "https://dialnet.unirioja.es", SEARCH_ONLY),
      oai(client, "tdx_cat_oai", "TDX • Catalan Open Theses", "https://www.tdx.cat/oai/request", "Consortium of Catalan Universities doctoral dissertations", listOf("es", "en"), "Doctoral Theses", "es", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, SCIENCE_ENGINEERING, HISTORY_HUMANITIES), "https://www.tdx.cat", FULLY_FUNCTIONAL),
      oai(client, "ddd_uab_oai", "UAB Barcelona • DDD Repository", "https://ddd.uab.cat/oai2d", "Universitat Autònoma de Barcelona science, CS & humanities archive", listOf("es", "en"), "Barcelona Research", "es", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, HISTORY_HUMANITIES, SCIENCE_ENGINEERING), "https://ddd.uab.cat", FULLY_FUNCTIONAL),
      oai(client, "buleria_unileon_oai", "Univ. León • BULERIA Open", "https://buleria.unileon.es/server/oai/request", "University of León biology, engineering & history repository", listOf("es", "en"), "León Repository", "es", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, SCIENCE_ENGINEERING), "https://buleria.unileon.es", FULLY_FUNCTIONAL),
      oai(client, "digibug_ugr_oai", "Univ. Granada • DIGIBUG", "https://digibug.ugr.es/oai/request", "University of Granada Arabic/Andalusi heritage, CS & psychology", listOf("es", "en", "ar"), "Granada Heritage", "es", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, ARABIC_LIBRARIES, ACADEMIC_RESEARCH), "https://digibug.ugr.es", FULLY_FUNCTIONAL),
      oai(client, "bielefeld_pub_oai", "Bielefeld Univ. • PUB Archive", "https://pub.uni-bielefeld.de/oai", "Bielefeld University open mathematics, linguistics & sociology", listOf("de", "en"), "Bielefeld Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, MATH_STATS, HISTORY_HUMANITIES), "https://pub.uni-bielefeld.de", FULLY_FUNCTIONAL),
      oai(client, "konstanz_kops_oai", "Univ. Konstanz • KOPS Archive", "https://kops.uni-konstanz.de/server/oai/request", "University of Konstanz philosophy, math, CS & social science", listOf("de", "en"), "Konstanz Research", "de", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, MATH_STATS, HISTORY_HUMANITIES), "https://kops.uni-konstanz.de", FULLY_FUNCTIONAL),
      oai(client, "fuberlin_refubium_oai", "FU Berlin • Refubium Archive", "https://refubium.fu-berlin.de/oai/request", "Freie Universität Berlin Arabic studies, math, medicine & law", listOf("de", "en", "ar"), "FU Berlin", "de", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, ARABIC_LIBRARIES, HISTORY_HUMANITIES), "https://refubium.fu-berlin.de", FULLY_FUNCTIONAL),
      oai(client, "potsdam_publishup_oai", "Univ. Potsdam • PublishUP", "https://publishup.uni-potsdam.de/oai", "University of Potsdam open university press books & monographs", listOf("de", "en"), "Potsdam Open Press", "de", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, ACADEMIC_RESEARCH, HISTORY_HUMANITIES), "https://publishup.uni-potsdam.de", FULLY_FUNCTIONAL),
      oai(client, "griffith_oai", "Griffith Univ. • Research (AU)", "https://research-repository.griffith.edu.au/server/oai/request", "Griffith University Australia open theses, health & environmental science", listOf("en"), "Griffith Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, ENGLISH_LIBRARIES, SCIENCE_ENGINEERING), "https://research-repository.griffith.edu.au", FULLY_FUNCTIONAL),
    )

  private fun usUniversityOai(client: OkHttpClient): List<BookProvider> =
    listOf(
      oai(client, "unl_digitalcommons_oai", "Univ. Nebraska • DigitalCommons", "https://digitalcommons.unl.edu/do/oai/", "UNL DigitalCommons mathematics, CS, biology & open textbooks", listOf("en"), "UNL Open Books", "en", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, MATH_STATS, ACADEMIC_RESEARCH, ENGLISH_LIBRARIES), "https://digitalcommons.unl.edu", FULLY_FUNCTIONAL),
      oai(client, "mtu_digitalcommons_oai", "Michigan Tech • DigitalCommons", "https://digitalcommons.mtu.edu/do/oai/", "Michigan Technological University engineering, forestry & computing", listOf("en"), "Engineering", "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, CS_PROGRAMMING, ACADEMIC_RESEARCH), "https://digitalcommons.mtu.edu", FULLY_FUNCTIONAL),
      oai(client, "smu_ink_oai", "SMU • InK Repository (Singapore)", "https://ink.library.smu.edu.sg/do/oai/", "Singapore Management University AI, computing, law & economics PDFs", listOf("en"), "SMU Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, CS_PROGRAMMING, GENERAL_MULTIDISCIPLINARY), "https://ink.library.smu.edu.sg", FULLY_FUNCTIONAL),
      oai(client, "missouri_mospace_oai", "Univ. Missouri • MOspace", "https://mospace.umsystem.edu/server/oai/request", "University of Missouri open dissertations, history & science PDFs", listOf("en"), "Missouri Theses", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, ENGLISH_LIBRARIES, HISTORY_HUMANITIES), "https://mospace.umsystem.edu", FULLY_FUNCTIONAL),
      oai(client, "wayne_digitalcommons_oai", "Wayne State • DigitalCommons", "https://digitalcommons.wayne.edu/do/oai/", "Wayne State University open medical, psychology & CS monographs", listOf("en"), "Wayne Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, SCIENCE_ENGINEERING, ENGLISH_LIBRARIES), "https://digitalcommons.wayne.edu", FULLY_FUNCTIONAL),
      oai(client, "uky_uknowledge_oai", "Univ. Kentucky • UKnowledge", "https://uknowledge.uky.edu/do/oai/", "University of Kentucky open textbooks, math & Appalachian history", listOf("en"), "UKnowledge Books", "en", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, ACADEMIC_RESEARCH, HISTORY_HUMANITIES), "https://uknowledge.uky.edu", FULLY_FUNCTIONAL),
      oai(client, "wustl_openscholar_oai", "WashU St. Louis • OpenScholar", "https://openscholarship.wustl.edu/do/oai/", "Washington University in St. Louis psychology, engineering & law", listOf("en"), "WashU Research", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, SCIENCE_ENGINEERING, ENGLISH_LIBRARIES), "https://openscholarship.wustl.edu", FULLY_FUNCTIONAL),
      oai(client, "clemson_tigerprints_oai", "Clemson Univ. • TigerPrints", "https://tigerprints.clemson.edu/do/oai/", "Clemson University computing, automotive engineering & education", listOf("en"), "Clemson Engineering", "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, CS_PROGRAMMING, ACADEMIC_RESEARCH), "https://tigerprints.clemson.edu", FULLY_FUNCTIONAL),
      oai(client, "ucf_stars_oai", "UCF • STARS Repository", "https://stars.library.ucf.edu/do/oai/", "University of Central Florida optics, simulation, CS & open books", listOf("en"), "UCF Optics & CS", "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, CS_PROGRAMMING, OPEN_TEXTBOOKS), "https://stars.library.ucf.edu", FULLY_FUNCTIONAL),
      oai(client, "pdx_scholar_oai", "Portland State • PDXScholar", "https://pdxscholar.library.pdx.edu/do/oai/", "Portland State University open-access textbooks & urban studies", listOf("en"), "PDX Open Textbooks", "en", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, ACADEMIC_RESEARCH, HISTORY_HUMANITIES), "https://pdxscholar.library.pdx.edu", FULLY_FUNCTIONAL),
      oai(client, "calpoly_digitalcommons_oai", "Cal Poly • DigitalCommons", "https://digitalcommons.calpoly.edu/do/oai/", "California Polytechnic software engineering, aerospace & math", listOf("en"), "Cal Poly STEM", "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, CS_PROGRAMMING, MATH_STATS), "https://digitalcommons.calpoly.edu", FULLY_FUNCTIONAL),
      oai(client, "unt_digitallib_oai", "UNT • Digital Library (Texas)", "https://digital.library.unt.edu/oai/", "University of North Texas digitized history, music & public texts", listOf("en"), "Texas Digital Library", "en", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, LITERATURE_PUBLIC_DOMAIN, ENGLISH_LIBRARIES), "https://digital.library.unt.edu", FULLY_FUNCTIONAL),
      oai(client, "usu_digitalcommons_oai", "Utah State • DigitalCommons", "https://digitalcommons.usu.edu/do/oai/", "Utah State University open educational textbooks, math & STEM", listOf("en"), "USU Open Education", "en", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, SCIENCE_ENGINEERING, ACADEMIC_RESEARCH), "https://digitalcommons.usu.edu", FULLY_FUNCTIONAL),
      oai(client, "mst_scholarsmine_oai", "Missouri S&T • Scholars' Mine", "https://scholarsmine.mst.edu/do/oai/", "Missouri University of Science & Technology physics & engineering", listOf("en"), "Engineering & Mining", "en", SCIENCE_ENGINEERING, setOf(SCIENCE_ENGINEERING, MATH_STATS, ACADEMIC_RESEARCH), "https://scholarsmine.mst.edu", FULLY_FUNCTIONAL),
      oai(client, "purdue_epubs_oai", "Purdue Univ. • e-Pubs", "https://docs.lib.purdue.edu/do/oai/", "Purdue University Press open books, aerospace, CS & statistics", listOf("en"), "Purdue e-Pubs", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, SCIENCE_ENGINEERING, CS_PROGRAMMING, OPEN_TEXTBOOKS), "https://docs.lib.purdue.edu", FULLY_FUNCTIONAL),
      oai(client, "byu_scholars_oai", "BYU • ScholarsArchive", "https://scholarsarchive.byu.edu/do/oai/", "Brigham Young University linguistics, Arabic, math & open books", listOf("en", "ar", "fr"), "BYU Scholarship", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, HISTORY_HUMANITIES, ENGLISH_LIBRARIES), "https://scholarsarchive.byu.edu", FULLY_FUNCTIONAL),
      oai(client, "uri_digitalcommons_oai", "Univ. Rhode Island • DigitalCommons", "https://digitalcommons.uri.edu/do/oai/", "URI open marine science, psychology & humanities PDFs", listOf("en"), "Marine & Psychology", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, SCIENCE_ENGINEERING, ENGLISH_LIBRARIES), "https://digitalcommons.uri.edu", FULLY_FUNCTIONAL),
      oai(client, "sjsu_scholarworks_oai", "San José State • ScholarWorks", "https://scholarworks.sjsu.edu/do/oai/", "San José State University Silicon Valley CS, engineering & LIS", listOf("en"), "Computer Science & LIS", "en", CS_PROGRAMMING, setOf(CS_PROGRAMMING, SCIENCE_ENGINEERING, ACADEMIC_RESEARCH), "https://scholarworks.sjsu.edu", FULLY_FUNCTIONAL),
      oai(client, "gvsu_scholarworks_oai", "Grand Valley • ScholarWorks", "https://scholarworks.gvsu.edu/do/oai/", "Grand Valley State University open math textbooks & inquiry guides", listOf("en"), "Open Math & Teaching", "en", OPEN_TEXTBOOKS, setOf(OPEN_TEXTBOOKS, MATH_STATS, ENGLISH_LIBRARIES), "https://scholarworks.gvsu.edu", FULLY_FUNCTIONAL),
      oai(client, "csuohio_engaged_oai", "Cleveland State • EngagedScholarship", "https://engagedscholarship.csuohio.edu/do/oai/", "Cleveland State University law, psychology, urban & STEM PDFs", listOf("en"), "CSU Scholarship", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, HISTORY_HUMANITIES, ENGLISH_LIBRARIES), "https://engagedscholarship.csuohio.edu", FULLY_FUNCTIONAL),
      oai(client, "wright_corescholar_oai", "Wright State • CORE Scholar", "https://corescholar.libraries.wright.edu/do/oai/", "Wright State University aerospace, CS, medicine & psychology", listOf("en"), "Wright State STEM", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, SCIENCE_ENGINEERING, CS_PROGRAMMING), "https://corescholar.libraries.wright.edu", FULLY_FUNCTIONAL),
      oai(client, "usm_aquila_oai", "Southern Miss • Aquila", "https://aquila.usm.edu/do/oai/", "University of Southern Mississippi history, literature & marine research", listOf("en"), "Aquila Archive", "en", HISTORY_HUMANITIES, setOf(HISTORY_HUMANITIES, LITERATURE_PUBLIC_DOMAIN, ACADEMIC_RESEARCH), "https://aquila.usm.edu", FULLY_FUNCTIONAL),
      oai(client, "uconn_opencommons_oai", "Univ. Connecticut • OpenCommons", "https://digitalcommons.lib.uconn.edu/do/oai/", "UConn open dissertations, chemistry, psychology & human rights", listOf("en"), "UConn OpenCommons", "en", ACADEMIC_RESEARCH, setOf(ACADEMIC_RESEARCH, SCIENCE_ENGINEERING, HISTORY_HUMANITIES), "https://digitalcommons.lib.uconn.edu", FULLY_FUNCTIONAL),
      oai(client, "rit_scholarworks_oai", "RIT • ScholarWorks", "https://repository.rit.edu/do/oai/", "Rochester Institute of Technology imaging science, AI, CS & design", listOf("en"), "RIT Computing & Imaging", "en", CS_PROGRAMMING, setOf(CS_PROGRAMMING, SCIENCE_ENGINEERING, ACADEMIC_RESEARCH), "https://repository.rit.edu", FULLY_FUNCTIONAL),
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
