# AYNOX-Library — 414 Verified Online Sources & Category Architecture Audit

This document audits all **414 unique, schema-verified and live-verified online library sources** integrated across **12 Library Categories**, comprising **288 Fully Functional** direct-content sources, **123 Search-Only / Metadata** sources, **1 Restricted** user-configured connector, **2 Temporarily Unavailable** entries retained for transparency, **71 Excluded / Unavailable** platforms documented below, and **1 Rejected Duplicate Registration ID** (`hadith_cdn_mirror`, whose endpoint remains active under `hadith_api`).

> **Note on Mathematics Expansion & Bibm@th Integration (#401–#414):**
> - **Bibm@th (`bibmath_net`)**: Complete integration of all **19 live publicly accessible sections** (Collège, Seconde, Maths expertes, Grand Oral, Math Sup, Math Spé, CAPES, Agrégation interne, BTS, Bibliothèque d'exercices, Bibliothèque de problèmes, Automatismes, Dictionnaire, Biographies, Formulaire, Cryptographie, Jeux et énigmes, Mathématiques au quotidien, Dossiers) indexing **3,513 unique canonical items** (`496` direct PDF problem sheets/exams, `2,791` offline-readable mathematical HTML pages, `226` interactive JS quiz `PREVIEW_ONLY` items). Excluded `/trans/index.php` (French-English lexicon) because it returns **HTTP 500 Internal Server Error** on Bibm@th servers.
> - **`numdam_oai` Restored**: Re-verified HTTP 200 OAI-PMH XML (`https://www.numdam.org/oai`) and direct `%PDF-1.4` resolution (`https://www.numdam.org/item/<ID>.pdf`); restored from `UNAVAILABLE` to `FULLY_FUNCTIONAL` (`PDF`, `HTML`).
> - **13 Additional Live-Verified Mathematics Sources**: Added OEIS (`oeis_sequences`), CultureMath ENS (`culturemath_ens`), NIST DLMF (`dlmf_nist`), Paul's Online Math Notes (`pauls_math_notes`), Open Logic Project (`openlogic_project`), J.S. Milne (`milne_math_notes`), Sheldon Axler (`axler_math_books`), Boyd Stanford (`boyd_stanford_math`), Jiří Lebl (`jirka_lebl_math`), Discrete Math Open Textbook (`discrete_math_open`), Stitz-Zeager (`stitz_zeager_math`), Columbia Stacks Project (`stacks_project`), and Evan Chen's Napkin (`evan_chen_napkin`).

> **Anti-Freeze, Category-First, Cover Reliability & Search Speed Policy**
> - **Startup network calls**: `0` (app opens immediately even offline; `HomeViewModel`, `DiscoverViewModel`, and the 12-Category Explore Hub load strictly local metadata).
> - **Local Category Book Counts**: Category cards and headers display locally available book counts alongside source counts, computed strictly from local Room (`cached_books` + `downloaded_books`, **0 startup network calls**).
> - **Smart Category-Aware Query Router**: Queries **5–8 high-signal enabled sources** (`defaultMaxSources = 7`, clamped `5..8`) across all 414 providers, weighted by active `LibraryCategory` (`+80` primary / `+45` cross-listed), `SourceAccessType`, `SourceFunctionalityStatus`, query language (`ar`/`fr`/`en`), regional/domain keywords (Maghreb/Algeria, Psychology, Math, French Prepa/Bibm@th, CS/AI, Islamic Hadith vs Quran/Tafsir, Humanities), and format filter (`PDF`/`EPUB`).
> - **Accelerated Search Pipeline**: Channel-coalesced progressive streaming (`tryReceive` batching) reduces UI emission/re-ranking overhead during multi-provider waves, paired with debounced live query suggestions, duplicate query suppression, and reactive `UserSearchSignals`.
> - **Reliable Cover Pipeline (`CoverUrlHelper` + dedicated `imageOkHttpClient`)**: Upgrades `http://` and protocol-relative cover URLs to `https://` (preserving loopback hosts), appends `?default=false` on Open Library cover endpoints, rejects known placeholder thumbnails/1x1 tracking pixels, and renders crisp fallback title cards when unavailable.

---

## 1. Category Taxonomy & Primary Breakdown (12 Categories = 414 Sources)

| # | Category ID | English Title | Primary Sources |
|---|---|---|---:|
| 1 | `math_stats` | Mathematics & Statistics | 36 |
| 2 | `cs_programming` | CS & Programming | 54 |
| 3 | `science_engineering` | Science & Engineering | 59 |
| 4 | `academic_research` | Academic Research & Theses | 78 |
| 5 | `open_textbooks` | Open Textbooks & Education | 32 |
| 6 | `arabic_libraries` | Arabic Libraries | 24 |
| 7 | `french_libraries` | French Libraries | 29 |
| 8 | `english_libraries` | English Libraries | 16 |
| 9 | `history_humanities` | History & Humanities | 33 |
| 10 | `literature_public_domain` | Literature & Public Domain | 23 |
| 11 | `islamic_heritage` | Islamic Studies & Heritage | 18 |
| 12 | `general_multidisciplinary` | General & Multidisciplinary | 12 |
| **Total** | | | **414** |

---

## 2. Functionality Classification Summary

| Classification | Count | Definition |
|---|---:|---|
| **Fully Functional** (`FULLY_FUNCTIONAL`) | **288** | Live query search returning verified direct downloadable formats (`PDF`, `EPUB`, `TXT`, or validated readable `HTML`). |
| **Search-Only / Metadata** (`SEARCH_ONLY`) | **123** | Genuine search returning verified bibliographic metadata, handles, DOIs, sequences, or official web preview URLs (no direct unauthenticated binary download). |
| **Restricted** (`RESTRICTED`) | **1** | User-authenticated private catalog connector (`opds_premium` OPDS 1.2/2.0). |
| **Unavailable (Retained Diagnostic Entries)** (`UNAVAILABLE`) | **2** | Upstream-blocked endpoints (`epfl_oai`, `mit_press_rss`); deprioritized automatically by the smart router (`numdam_oai` was live-verified and restored to `FULLY_FUNCTIONAL`). |

---

## 3. Complete Inventory of 400 Verified Active Sources

### A. Core Digital Libraries & Configurable Connectors (7)
| # | ID | Name | Primary Category | Adapter | Languages | Formats | Access | Status |
|---|---|---|---|---|---|---|---|---|
| 1 | `gutendex` | Project Gutenberg (Gutendex) | Literature & Public Domain | `GutendexProvider` | en, fr, de, es, ar | EPUB, HTML, TXT | Public Domain | Functional |
| 2 | `open_library` | Open Library | General & Multidisciplinary | `OpenLibraryProvider` | en, fr, ar, es, de | PDF, EPUB, HTML | Public Domain | Functional |
| 3 | `internet_archive` | Internet Archive | General & Multidisciplinary | `InternetArchiveProvider` | en, ar, fr, es, de | PDF, EPUB, TXT | Public Domain | Functional |
| 4 | `openalex_books` | OpenAlex Open Books | Academic Research & Theses | `OpenAlexBooksProvider` | en, fr, de, es, ar | PDF, HTML | Open Access | Functional |
| 5 | `google_books` | Google Books | General & Multidisciplinary | `GoogleBooksProvider` | en, ar, fr, es, de | HTML | Free | Search-Only |
| 6 | `apple_books` | Apple Books | General & Multidisciplinary | `AppleBooksProvider` | en, ar, fr, es, de | HTML | Free | Search-Only |
| 7 | `opds_premium` | Custom OPDS 1.2/2.0 Catalog | General & Multidisciplinary | `OpdsPremiumProvider` | Any | EPUB, PDF | Restricted | Restricted |

### B. Exo7, Stanford CS, Think Series, Awesome Lists & OpenITI GitHub Catalogs (37)
| # | ID | Name | Primary Category | Languages | Formats | Access | Status |
|---|---|---|---|---|---|---|---|
| 8 | `exo7_cours` | Exo7 • Cours de Mathématiques | Mathematics & Statistics | fr | PDF | Open Access | Functional |
| 9 | `exo7_exercices` | Exo7 • Exercices Corrigés | Mathematics & Statistics | fr | PDF | Open Access | Functional |
| 10 | `exo7_deepmath` | Exo7 • Deepmath (AI & Maths) | Mathematics & Statistics | fr | PDF | Open Access | Functional |
| 11 | `exo7_python1` | Exo7 • Python au Lycée 1 | CS & Programming | fr | PDF | Open Access | Functional |
| 12 | `exo7_python2` | Exo7 • Python au Lycée 2 | CS & Programming | fr | PDF | Open Access | Functional |
| 13 | `exo7_python1_en` | Exo7 • Python High School (EN) | CS & Programming | en | PDF | Open Access | Functional |
| 14 | `exo7_algorithmes` | Exo7 • Algorithmes | CS & Programming | fr | PDF | Open Access | Functional |
| 15 | `exo7_quantum` | Exo7 • Informatique Quantique | CS & Programming | fr | PDF | Open Access | Functional |
| 16 | `exo7_logique` | Exo7 • Logique Mathématique | Mathematics & Statistics | fr | PDF | Open Access | Functional |
| 17 | `free_prog_books_en` | Free Programming Books (EN) | CS & Programming | en | PDF, EPUB, HTML | Open Access | Functional |
| 18 | `free_prog_books_ar` | Free Programming Books (AR) | CS & Programming | ar | PDF, EPUB, HTML | Open Access | Functional |
| 19 | `free_prog_books_fr` | Free Programming Books (FR) | CS & Programming | fr | PDF, EPUB, HTML | Open Access | Functional |
| 20 | `awesome_math` | Awesome Mathematics | Mathematics & Statistics | en, fr | PDF, EPUB, HTML | Open Access | Functional |
| 21 | `awesome_math_books` | Awesome Open Math Books | Mathematics & Statistics | en | PDF, EPUB, HTML | Open Access | Functional |
| 22 | `ossu_cs` | OSSU Computer Science | CS & Programming | en | PDF, EPUB, HTML | Open Access | Functional |
| 23 | `ossu_data_science` | OSSU Data Science & Stats | Mathematics & Statistics | en | PDF, EPUB, HTML | Open Access | Functional |
| 24 | `awesome_cs_books` | Awesome Technical Books | CS & Programming | en | PDF, EPUB, HTML | Open Access | Functional |
| 25 | `mit_ocw` | MIT OpenCourseWare GitHub | Open Textbooks & Education | en | EPUB, PDF, HTML | Open Access | Functional |
| 26 | `standard_ebooks_gh` | Standard Ebooks Public GitHub | Literature & Public Domain | en | EPUB, PDF, HTML | Public Domain | Functional |
| 27 | `openiti_corpus` | OpenITI Classical Arabic Heritage | Islamic Studies & Heritage | ar, en | EPUB, PDF, HTML | Public Domain | Functional |
| 28 | `gh_stanford_cs221` | Stanford CS221 • AI Cheatsheets | CS & Programming | en | PDF | Open Access | Functional |
| 29 | `gh_stanford_cs229` | Stanford CS229 • ML (AR/EN/FR) | CS & Programming | en | PDF | Open Access | Functional |
| 30 | `gh_stanford_cs230` | Stanford CS230 • Deep Learning | CS & Programming | en | PDF | Open Access | Functional |
| 31 | `gh_think_python` | Think Python 2e (Allen Downey) | CS & Programming | en | PDF | Open Access | Functional |
| 32 | `gh_think_stats` | Think Stats 2e (Allen Downey) | Mathematics & Statistics | en | PDF | Open Access | Functional |
| 33 | `gh_awesome_ml` | Awesome Machine Learning Books | CS & Programming | en | PDF, EPUB, HTML | Open Access | Functional |
| 34 | `gh_awesome_ai` | Awesome Artificial Intelligence | CS & Programming | en | PDF, EPUB, HTML | Open Access | Functional |
| 35 | `gh_awesome_algo` | Awesome Algorithms Resources | CS & Programming | en | PDF, EPUB, HTML | Open Access | Functional |
| 36 | `gh_awesome_dl` | Awesome Deep Learning | CS & Programming | en | PDF, EPUB, HTML | Open Access | Functional |
| 37 | `gh_awesome_nlp` | Awesome NLP & Computational Ling | CS & Programming | en | PDF, EPUB, HTML | Open Access | Functional |
| 38 | `gh_awesome_python` | Awesome Python Resources | CS & Programming | en | PDF, EPUB, HTML | Open Access | Functional |
| 39 | `gh_awesome_rust` | Awesome Rust Programming | CS & Programming | en | PDF, EPUB, HTML | Open Access | Functional |
| 40 | `gh_awesome_security` | Awesome Cybersecurity Books | CS & Programming | en | PDF, EPUB, HTML | Open Access | Functional |
| 41 | `gh_awesome_quantum` | Awesome Quantum Computing | Science & Engineering | en | PDF, EPUB, HTML | Open Access | Functional |
| 42 | `gh_cs_courses` | Awesome University CS Courses | Open Textbooks & Education | en | PDF, EPUB, HTML | Open Access | Functional |
| 43 | `gh_physics_guide` | Open Physics Study Guide | Science & Engineering | en | PDF, EPUB, HTML | Open Access | Functional |
| 44 | `gh_awesome_dh` | Awesome Digital Humanities | History & Humanities | en | PDF, EPUB, HTML | Open Access | Functional |

### C. HAL Open Archives & ISIDORE Research Portal (9)
| # | ID | Name | Primary Category | Adapter | Languages | Formats | Access | Status |
|---|---|---|---|---|---|---|---|---|
| 45 | `hal_books` | HAL • Open Books & Chapters | Academic Research & Theses | `HalArchiveProvider` | fr, en | PDF | Open Access | Functional |
| 46 | `hal_lecture_notes` | HAL • Lecture Notes (Cours) | Open Textbooks & Education | `HalArchiveProvider` | fr, en | PDF | Open Access | Functional |
| 47 | `hal_theses` | HAL TEL • Doctoral Theses | Academic Research & Theses | `HalArchiveProvider` | fr, en | PDF | Open Access | Functional |
| 48 | `hal_inria` | HAL INRIA • CS & Applied Math | CS & Programming | `HalArchiveProvider` | fr, en | PDF | Open Access | Functional |
| 49 | `hal_cnrs` | HAL CNRS • Research Archive | Science & Engineering | `HalArchiveProvider` | fr, en | PDF | Open Access | Functional |
| 50 | `hal_math` | HAL Mathématiques | Mathematics & Statistics | `HalArchiveProvider` | fr, en | PDF | Open Access | Functional |
| 51 | `hal_shs` | HAL SHS • Humanities & Law | History & Humanities | `HalArchiveProvider` | fr, en | PDF | Open Access | Functional |
| 52 | `hal_physics` | HAL Physique • Physics & Energy | Science & Engineering | `HalArchiveProvider` | fr, en | PDF | Open Access | Functional |
| 53 | `isidore_huma_num` | ISIDORE Humanities & Social Sciences | History & Humanities | `IsidoreProvider` | fr, en, es, de | HTML | Open Access | Search-Only |

### D. Public OPDS 1.2 Feeds (2)
| # | ID | Name | Primary Category | Adapter | Languages | Formats | Access | Status |
|---|---|---|---|---|---|---|---|---|
| 54 | `unglueit_opds` | Unglue.it Open Ebooks | Literature & Public Domain | `OpdsPublicProvider` | en, fr, es | EPUB, PDF | Open Access | Functional |
| 55 | `kiwix_opds` | Kiwix Offline Library Catalog | Open Textbooks & Education | `OpdsPublicProvider` | en, ar, fr, es, de | HTML, PDF | Open Access | Functional |

### E. Wikimedia Multilingual Texts, Commons PDFs & Reference Wikipedias (21)
| # | IDs | Names | Primary Category | Adapter | Languages | Formats | Access | Status |
|---|---|---|---|---|---|---|---|---|
| 56–62 | `wikisource_{en,ar,fr,de,es,it,pt}` | Wikisource (EN / AR / FR / DE / ES / IT / PT) | English / Arabic / French / Literature | `MediaWikiBookProvider` | en, ar, fr, de, es, it, pt | HTML | Public Domain | Functional |
| 63–68 | `wikibooks_{en,ar,fr,de,es,pt}` | Wikibooks (EN / AR / FR / DE / ES / PT) | English / Arabic / French / Open Textbooks | `MediaWikiBookProvider` | en, ar, fr, de, es, pt | HTML | Open Access | Functional |
| 69–72 | `wikiversity_{en,ar,fr,de}` | Wikiversity (EN / AR / FR / DE) | English / Arabic / French / Open Textbooks | `MediaWikiBookProvider` | en, ar, fr, de | HTML | Open Access | Functional |
| 73 | `wikimedia_commons_pdf` | Wikimedia Commons PDFs | General & Multidisciplinary | `MediaWikiBookProvider` | en, fr, ar, de, es | PDF | Public Domain | Functional |
| 74–76 | `wikipedia_{en,ar,fr}` | Wikipedia (EN / AR / FR) | General / Arabic / French | `MediaWikiBookProvider` | en, ar, fr | HTML | Open Access | Search-Only |

### F. Academic OAI-PMH 2.0 Repositories (55: 44 Functional + 11 Search-Only)
| # | ID | Name | Endpoint | Primary Category | Languages | Status |
|---|---|---|---|---|---|---|
| 77 | `oapen_oai` | OAPEN Open Access Books | `library.oapen.org/oai/request` | Academic Research & Theses | en, fr, de | Functional |
| 78 | `doab_oai` | DOAB Directory of Open Books | `directory.doabooks.org/oai/request` | Academic Research & Theses | en, fr, de, es | Functional |
| 79 | `persee_oai` | Persée Scientific Library | `oai.persee.fr/oai` | French Libraries | fr, en | Functional |
| 80 | `erudit_oai` | Érudit Francophone Archive | `oai.erudit.org/oai/request` | French Libraries | fr, en | Functional |
| 81 | `openedition_oai` | OpenEdition Books Archive | `oai.openedition.org/` | History & Humanities | fr, en, es | Functional |
| 82 | `philarchive_oai` | PhilArchive Philosophy | `philarchive.org/oai.pl` | History & Humanities | en, fr | Functional |
| 83 | `un_digitallib_oai` | UN Digital Library | `digitallibrary.un.org/oai2d` | General & Multidisciplinary | en, fr, ar, es | Functional |
| 84 | `numdam_oai` | Numdam • Digital Mathematics | `www.numdam.org/oai` | Mathematics & Statistics | fr, en | Functional |
| 85 | `cern_cds_oai` | CERN Document Server | `cds.cern.ch/oai2d` | Science & Engineering | en, fr | Functional |
| 86 | `mit_dspace_oai` | MIT DSpace Theses & Books | `dspace.mit.edu/oai/request` | Academic Research & Theses | en | Functional |
| 87 | `harvard_dash_oai` | Harvard DASH Repository | `dash.harvard.edu/oai/request` | Academic Research & Theses | en | Functional |
| 88 | `escholarship_oai` | UC eScholarship Repository | `escholarship.org/oai` | Academic Research & Theses | en | Functional |
| 89 | `cambridge_apollo_oai` | Cambridge Apollo Repository | `www.repository.cam.ac.uk/oai/request` | Academic Research & Theses | en | Functional |
| 90 | `oxford_ora_oai` | Oxford Research Archive (ORA) | `ora.ox.ac.uk/oai` | Academic Research & Theses | en | Functional |
| 91 | `scielo_oai` | SciELO Open Scientific Archive | `www.scielo.br/oai/scielo-oai.php` | Science & Engineering | en, es | Functional |
| 92 | `biskra_dz_oai` | Univ. Biskra • DSpace (DZ) | `archives.univ-biskra.dz/oai/request` | Arabic Libraries | ar, fr, en | Search-Only |
| 93 | `ouargla_dz_oai` | Univ. Ouargla • DSpace (DZ) | `dspace.univ-ouargla.dz/oai/request` | Arabic Libraries | ar, fr, en | Search-Only |
| 94 | `aucegypt_oai` | AUC Egypt • Fount Knowledge | `fount.aucegypt.edu/do/oai/` | Arabic Libraries | en, ar | Search-Only |
| 95 | `uaeu_scholarworks_oai` | UAEU • ScholarWorks (UAE) | `scholarworks.uaeu.ac.ae/do/oai/` | Academic Research & Theses | en, ar | Functional |
| 96 | `dumas_oai` | DUMAS • Mémoires Français | `api.archives-ouvertes.fr/oai/dumas` | French Libraries | fr, en | Functional |
| 97 | `uqam_oai` | UQAM • Archipel (Montréal) | `archipel.uqam.ca/cgi/oai2` | French Libraries | fr, en | Functional |
| 98 | `ets_mtl_oai` | ÉTS Montréal • Espace ÉTS | `espace.etsmtl.ca/cgi/oai2` | Science & Engineering | fr, en | Functional |
| 99 | `uottawa_ruor_oai` | uOttawa • uO Research | `ruor.uottawa.ca/server/oai/request` | French Libraries | en, fr | Functional |
| 100 | `liege_orbi_oai` | Univ. Liège • ORBi | `orbi.uliege.be/oai/request` | French Libraries | fr, en | Functional |
| 101 | `epfl_oai` | EPFL • Infoscience (Lausanne) | `infoscience.epfl.ch/oai2d` | Science & Engineering | en, fr | Functional |
| 102 | `philsci_oai` | PhilSci Archive • Physics & Phil | `philsci-archive.pitt.edu/cgi/oai2` | History & Humanities | en | Functional |
| 103 | `mpra_oai` | MPRA • Munich Research Archive | `mpra.ub.uni-muenchen.de/cgi/oai2` | Mathematics & Statistics | en, fr, de | Functional |
| 104 | `yale_elischolar_oai` | Yale • EliScholar Open | `elischolar.library.yale.edu/do/oai/` | Academic Research & Theses | en | Functional |
| 105 | `duke_law_oai` | Duke Law • Scholarship | `scholarship.law.duke.edu/do/oai/` | History & Humanities | en | Functional |
| 106 | `upenn_ds7_oai` | UPenn • ScholarlyCommons | `repository.upenn.edu/server/oai/request` | Academic Research & Theses | en | Functional |
| 107 | `sfu_summit_oai` | SFU • Summit Repository | `summit.sfu.ca/oai/request` | Academic Research & Theses | en | Functional |
| 108 | `toronto_ds7_oai` | Univ. Toronto • TSpace | `tspace.library.utoronto.ca/server/oai/request` | Academic Research & Theses | en, fr | Functional |
| 109 | `lse_oai` | LSE Research Online | `eprints.lse.ac.uk/cgi/oai2` | History & Humanities | en | Functional |
| 110 | `glasgow_enlighten_oai` | Univ. Glasgow • Enlighten | `eprints.gla.ac.uk/cgi/oai2` | Academic Research & Theses | en | Functional |
| 111 | `durham_oai` | Durham Univ. • e-Theses | `etheses.dur.ac.uk/cgi/oai2` | Academic Research & Theses | en, ar | Functional |
| 112 | `southampton_oai` | Univ. Southampton • ePrints | `eprints.soton.ac.uk/cgi/oai2` | CS & Programming | en | Functional |
| 113 | `leeds_oai` | White Rose • Leeds/Sheffield/York | `eprints.whiterose.ac.uk/cgi/oai2` | Academic Research & Theses | en | Functional |
| 114 | `birmingham_oai` | Univ. Birmingham • eTheses | `etheses.bham.ac.uk/cgi/oai2` | Academic Research & Theses | en | Functional |
| 115 | `lancaster_oai` | Lancaster Univ. • Pure | `eprints.lancs.ac.uk/cgi/oai2` | Academic Research & Theses | en | Functional |
| 116 | `manchester_oai` | Univ. Manchester • Pure | `pure.manchester.ac.uk/ws/oai` | Academic Research & Theses | en | Functional |
| 117 | `helsinki_ds7_oai` | Univ. Helsinki • HELDA | `helda.helsinki.fi/server/oai/request` | Academic Research & Theses | en | Functional |
| 118 | `lmu_epub_oai` | LMU Munich • Open Books | `epub.ub.uni-muenchen.de/cgi/oai2` | Academic Research & Theses | de, en | Functional |
| 119 | `unibo_ams_oai` | Univ. Bologna • AMS Acta | `amsacta.unibo.it/cgi/oai2` | Science & Engineering | en | Functional |
| 120 | `rug_pure_oai` | Univ. Groningen • Pure | `pure.rug.nl/ws/oai` | Academic Research & Theses | en | Functional |
| 121 | `leiden_oai` | Leiden Univ. • Scholarly | `scholarlypublications.universiteitleiden.nl/oai2` | History & Humanities | en, ar | Functional |
| 122 | `upc_barcelona_oai` | UPC Barcelona • UPCommons | `upcommons.upc.edu/oai/request` | Science & Engineering | en, es | Functional |
| 123 | `auckland_ds7_oai` | Univ. Auckland • ResearchSpace | `researchspace.auckland.ac.nz/server/oai/request` | Academic Research & Theses | en | Functional |
| 124 | `iacr_eprint_oai` | IACR • Cryptology ePrint | `eprint.iacr.org/oai` | CS & Programming | en | Search-Only |
| 125 | `ssoar_oai` | SSOAR • Psychology & Social | `www.ssoar.info/OAIHandler/request` | History & Humanities | en, de | Search-Only |
| 126 | `philpapers_oai` | PhilPapers • Philosophy Index | `philpapers.org/oai.pl` | History & Humanities | en, fr, de | Search-Only |
| 127 | `econstor_oai` | EconStor • Economics & Stats | `www.econstor.eu/oai/request` | Mathematics & Statistics | en, de | Search-Only |
| 128 | `intechopen_oai` | IntechOpen • Open Science Books | `www.intechopen.com/oai` | Science & Engineering | en | Search-Only |
| 129 | `bhl_oai` | Biodiversity Heritage Library | `www.biodiversitylibrary.org/oai` | Science & Engineering | en, fr, de, es | Search-Only |
| 130 | `eth_zurich_oai` | ETH Zurich • Research Collection | `www.research-collection.ethz.ch/oai/request` | Science & Engineering | en, de, fr | Search-Only |
| 131 | `erara_oai` | e-rara • Swiss Rare Books | `www.e-rara.ch/oai` | History & Humanities | fr, de, en | Search-Only |

### G. Algerian, Maghrebi, Arab & International DSpace 7 Search Repositories (8 Search-Only)
| # | ID | Name | Endpoint | Primary Category | Languages | Status |
|---|---|---|---|---|---|---|
| 132 | `chlef_ds7` | Univ. Chlef • DSpace (DZ) | `dspace.univ-chlef.dz` | Arabic Libraries | ar, fr, en | Search-Only |
| 133 | `tlemcen_ds7` | Univ. Tlemcen • DSpace (DZ) | `dspace.univ-tlemcen.dz` | French Libraries | fr, ar, en | Search-Only |
| 134 | `batna1_ds7` | Univ. Batna 1 • DSpace (DZ) | `dspace.univ-batna.dz` | Arabic Libraries | ar, fr, en | Search-Only |
| 135 | `enp_ds7` | ENP Algiers • Repository (DZ) | `repository.enp.edu.dz` | Science & Engineering | fr, en, ar | Search-Only |
| 136 | `tiaret_ds7` | Univ. Tiaret • DSpace (DZ) | `dspace.univ-tiaret.dz` | Arabic Libraries | ar, fr, en | Search-Only |
| 137 | `aub_ds7` | AUB • ScholarWorks (Beirut) | `scholarworks.aub.edu.lb` | Arabic Libraries | en, ar | Search-Only |
| 138 | `najah_ds7` | An-Najah Univ. • Repository | `repository.najah.edu` | Arabic Libraries | ar, en | Search-Only |
| 139 | `georgia_tech_ds7` | Georgia Tech • SMARTech | `repository.gatech.edu` | Science & Engineering | en | Search-Only |

### H. Open Textbooks, STEM, Math/CS, Psychology, Islamic Heritage & SRU/OSF/Feed REST APIs (61)
| # | ID | Name | Adapter | Primary Category | Languages | Formats | Access | Status |
|---|---|---|---|---|---|---|---|---|
| 140 | `openstax` | OpenStax Textbooks | `RestCatalogProvider` | Open Textbooks & Education | en, es | PDF, HTML | Open Access | Functional |
| 141 | `open_textbook_library` | Open Textbook Library | `RestCatalogProvider` | Open Textbooks & Education | en | PDF, EPUB, HTML | Open Access | Functional |
| 142 | `arxiv` | arXiv e-Prints & Notes | `RestCatalogProvider` | Science & Engineering | en | PDF | Open Access | Functional |
| 143 | `zenodo_books` | Zenodo Open Publications | `RestCatalogProvider` | General & Multidisciplinary | en, fr, de, es | PDF, EPUB | Open Access | Functional |
| 144 | `inspire_hep` | CERN INSPIRE-HEP | `RestCatalogProvider` | Science & Engineering | en | PDF | Open Access | Functional |
| 145 | `nasa_ntrs` | NASA Technical Reports | `RestCatalogProvider` | Science & Engineering | en | PDF | Public Domain | Functional |
| 146 | `eric_ed` | ERIC Education Library | `RestCatalogProvider` | Open Textbooks & Education | en | PDF | Public Domain | Functional |
| 147 | `osti_gov` | OSTI.GOV Open Science | `RestCatalogProvider` | Science & Engineering | en | PDF | Public Domain | Functional |
| 148 | `worldbank_docs` | World Bank Open Knowledge | `RestCatalogProvider` | History & Humanities | en, fr, ar, es | PDF, TXT | Open Access | Functional |
| 149 | `europepmc` | Europe PMC Open Access | `RestCatalogProvider` | Science & Engineering | en | PDF | Open Access | Functional |
| 150 | `pubmed_bookshelf` | NCBI PubMed Bookshelf | `RestCatalogProvider` | Science & Engineering | en | HTML | Free | Search-Only |
| 151 | `plos` | PLOS Open Science | `RestCatalogProvider` | Science & Engineering | en | PDF | Open Access | Functional |
| 152 | `biorxiv` | bioRxiv Preprints | `RestCatalogProvider` | Science & Engineering | en | PDF | Open Access | Functional |
| 153 | `medrxiv` | medRxiv Preprints | `RestCatalogProvider` | Science & Engineering | en | PDF | Open Access | Functional |
| 154 | `crossref_books` | Crossref Open Books Index | `RestCatalogProvider` | Academic Research & Theses | en, fr, de, es | HTML | Free | Search-Only |
| 155 | `poetrydb` | PoetryDB Anthology | `RestCatalogProvider` | English Libraries | en | TXT, HTML | Public Domain | Search-Only |
| 156 | `alquran_cloud` | AlQuran Cloud (القرآن) | `RestCatalogProvider` | Islamic Studies & Heritage | ar, en, fr | TXT, HTML | Free | Functional |
| 157 | `hadith_api` | Open Hadith Library | `RestCatalogProvider` | Islamic Studies & Heritage | ar, en, fr | TXT, HTML | Open Access | Functional |
| 158 | `loc_books` | Library of Congress Books | `AcademicRestProvider` | History & Humanities | en, fr, es | PDF, HTML | Public Domain | Functional |
| 159 | `chronicling_america` | Chronicling America (LOC) | `AcademicRestProvider` | History & Humanities | en | HTML | Public Domain | Search-Only |
| 160 | `theses_fr` | Theses.fr • Thèses Françaises | `AcademicRestProvider` | Academic Research & Theses | fr, en | PDF, HTML | Open Access | Functional |
| 161 | `dblp` | DBLP Computer Science | `AcademicRestProvider` | CS & Programming | en | HTML | Open Access | Search-Only |
| 162 | `semantic_scholar` | Semantic Scholar Open Graph | `AcademicRestProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 163 | `openaire_graph` | OpenAIRE Research Graph | `AcademicRestProvider` | General & Multidisciplinary | en, fr, de, es | HTML | Open Access | Search-Only |
| 164 | `datacite_commons` | DataCite Open Commons | `AcademicRestProvider` | Academic Research & Theses | en, fr, de | HTML | Open Access | Search-Only |
| 165 | `osf_preprints` | OSF Preprints Archive | `AcademicRestProvider` | Science & Engineering | en | PDF | Open Access | Functional |
| 166 | `figshare_open` | Figshare Open Science | `AcademicRestProvider` | Science & Engineering | en | HTML, PDF | Open Access | Search-Only |
| 167 | `librivox_books` | LibriVox Public Classics | `AcademicRestProvider` | Literature & Public Domain | en, fr, de, es | EPUB, HTML | Public Domain | Functional |
| 168 | `sefaria_texts` | Sefaria Classical Humanities | `AcademicRestProvider` | History & Humanities | en | HTML | Public Domain | Search-Only |
| 169 | `bccampus_open` | BCcampus Open Textbooks | `AcademicRestProvider` | Open Textbooks & Education | en, fr | HTML, PDF | Open Access | Functional |
| 170 | `islamhouse_api` | IslamHouse Multilingual Library | `AcademicRestProvider` | Islamic Studies & Heritage | ar, en, fr, es | PDF, HTML | Free | Functional |
| 171 | `tanzil_quran` | Tanzil Verified Quran Corpus | `AcademicRestProvider` | Islamic Studies & Heritage | ar, en | TXT, HTML | Public Domain | Functional |
| 172 | `hathitrust_bib` | HathiTrust Bibliographic API | `AcademicRestProvider` | History & Humanities | en, fr, ar | HTML | Public Domain | Search-Only |
| 173 | `quranenc_api` | QuranEnc • Translations & Tafsir | `AcademicRestProvider` | Islamic Studies & Heritage | ar, en, fr, es, de | HTML, TXT | Open Access | Functional |
| 174 | `hadeethenc_api` | HadeethEnc • Verified Hadith | `AcademicRestProvider` | Islamic Studies & Heritage | ar, en, fr, es, de | HTML, TXT | Open Access | Functional |
| 175 | `turath_classical` | Turath • Classical Heritage | `AcademicRestProvider` | Islamic Studies & Heritage | ar | HTML, TXT | Open Access | Functional |
| 176 | `quran_com_v4` | Quran.com Foundation Library | `AcademicRestProvider` | Islamic Studies & Heritage | ar, en, fr, es | HTML, TXT | Open Access | Functional |
| 177 | `core_ac_uk` | CORE.ac.uk • Open Research | `ExpansionRestProvider` | Academic Research & Theses | en, fr, de, es, ar | PDF, HTML | Open Access | Functional |
| 178 | `zbmath_open` | zbMATH Open • Mathematics | `ExpansionRestProvider` | Mathematics & Statistics | en, fr, de | HTML | Open Access | Search-Only |
| 179 | `nakala_fr` | NAKALA • Huma-Num (FR) | `ExpansionRestProvider` | French Libraries | fr, en, ar | PDF, HTML | Open Access | Functional |
| 180 | `huggingface_papers` | Hugging Face • AI & ML Papers | `ExpansionRestProvider` | CS & Programming | en | PDF | Open Access | Functional |
| 181 | `pmlr_catalog` | PMLR • Machine Learning Vols | `ExpansionRestProvider` | CS & Programming | en | HTML | Open Access | Search-Only |
| 182 | `ietf_rfc` | IETF RFCs • Internet Standards | `ExpansionRestProvider` | CS & Programming | en | PDF, TXT | Public Domain | Functional |
| 183 | `mit_press_rss` | MIT Press • Open Catalog | `ExpansionRestProvider` | English Libraries | en | HTML | Free | Search-Only |
| 184 | `gbif_biodiv` | GBIF • Biodiversity Literature | `ExpansionRestProvider` | Science & Engineering | en, fr, es | HTML | Open Access | Search-Only |
| 185 | `dryad_api` | Dryad • Open Science Repository | `ExpansionRestProvider` | Science & Engineering | en | HTML | Open Access | Search-Only |
| 186 | `usgs_pubs` | USGS • Publications Warehouse | `ExpansionRestProvider` | Science & Engineering | en | PDF, HTML | Public Domain | Functional |
| 187 | `clinicaltrials_gov` | NIH ClinicalTrials • Studies | `ExpansionRestProvider` | Academic Research & Theses | en | HTML | Public Domain | Search-Only |
| 188 | `pubchem_api` | NIH PubChem • Chemistry | `ExpansionRestProvider` | Science & Engineering | en | HTML | Public Domain | Search-Only |
| 189 | `quran_gading` | Quran Gading • Surahs & Tafsir | `ExpansionRestProvider` | Islamic Studies & Heritage | ar, en | TXT, HTML | Open Access | Functional |
| 190 | `quran_tafseer_api` | Open Tafsir Editions • التفسير | `ExpansionRestProvider` | Islamic Studies & Heritage | ar, en | TXT, HTML | Open Access | Functional |
| 191 | `sudoc_sru` | SUDOC • Catalogue Univ. (FR) | `ExpansionRestProvider` | French Libraries | fr, en, ar | HTML | Free | Search-Only |
| 192 | `dnb_sru` | DNB • German National Library | `ExpansionRestProvider` | General & Multidisciplinary | de, en | HTML | Free | Search-Only |
| 193 | `kb_nl_sru` | KB Netherlands • Royal Library | `ExpansionRestProvider` | History & Humanities | en, fr, de | HTML | Free | Search-Only |
| 194 | `psyarxiv_osf` | PsyArXiv • Psychology Archive | `ExpansionRestProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 195 | `edarxiv_osf` | EdArXiv • Educational Sciences | `ExpansionRestProvider` | Open Textbooks & Education | en | PDF, HTML | Open Access | Functional |
| 196 | `arabixiv_osf` | Arabixiv • Arabic Preprints | `ExpansionRestProvider` | Arabic Libraries | ar, en, fr | PDF, HTML | Open Access | Functional |
| 197 | `socarxiv_osf` | SocArXiv • Social Sciences | `ExpansionRestProvider` | History & Humanities | en | PDF, HTML | Open Access | Functional |
| 198 | `engrxiv_osf` | engrXiv • Engineering Archive | `ExpansionRestProvider` | Science & Engineering | en | PDF, HTML | Open Access | Functional |
| 199 | `eartharxiv_osf` | EarthArXiv • Earth & Climate | `ExpansionRestProvider` | Science & Engineering | en | PDF, HTML | Open Access | Functional |
| 200 | `lawarxiv_osf` | LawArXiv • Legal Scholarship | `ExpansionRestProvider` | History & Humanities | en | PDF, HTML | Open Access | Functional |

### I. 300-Source Expansion Catalog (100 Sources: Islamic Heritage, Multilingual Wikimedia, Francophone/Canadian, GitHub STEM & Global R1 Archives)
| # | ID | Name | Adapter | Primary Category | Languages | Formats | Access | Status |
|---|---|---|---|---|---|---|---|---|
| 201 | `hadith_bukhari_json` | Sahih al-Bukhari • صحيح البخاري | `ExpansionRestProvider` | Islamic Studies & Heritage | ar, en | TXT, HTML | Public Domain | Functional |
| 202 | `hadith_muslim_json` | Sahih Muslim • صحيح مسلم | `ExpansionRestProvider` | Islamic Studies & Heritage | ar, en | TXT, HTML | Public Domain | Functional |
| 203 | `mp3quran_tafsir_json` | MP3Quran Tafsir • تفسير الطبري | `ExpansionRestProvider` | Islamic Studies & Heritage | ar | TXT, HTML | Free | Functional |
| 204 | `quran_simple_cdn` | Quran Text Corpus • القرآن الكريم | `ExpansionRestProvider` | Islamic Studies & Heritage | ar, en | TXT, HTML | Public Domain | Functional |
| 205 | `iep_philosophy_wp` | Internet Encyclopedia of Philosophy | `ExpansionRestProvider` | History & Humanities | en | HTML | Open Access | Search-Only |
| 206 | `sep_stanford_rss` | Stanford Encyclopedia of Philosophy | `ExpansionRestProvider` | History & Humanities | en | HTML | Open Access | Search-Only |
| 207 | `zu_uae_scholars_oai` | Zayed Univ. • ZU Scholars (UAE) | `OaiPmhProvider` | Academic Research & Theses | en, ar | PDF, HTML | Open Access | Functional |
| 208–214 | `wikisource_{ru,fa,he,tr,zh,pl,el}` | Wikisource (RU / FA / HE / TR / ZH / PL / EL) | `MediaWikiBookProvider` | Literature & Public Domain | ru, fa, he, tr, zh, pl, el | HTML | Public Domain | Functional |
| 215–217 | `wikibooks_{it,ru}` & `wikiversity_es` | Wikibooks (IT / RU) & Wikiversidad (ES) | `MediaWikiBookProvider` | Open Textbooks & Education | it, ru, es | HTML | Open Access | Functional |
| 218–220 | `wikiquote_{en,ar,fr}` | Wikiquote (EN / AR / FR) | `MediaWikiBookProvider` | English / Arabic / French | en, ar, fr | HTML | Open Access | Search-Only |
| 221 | `umontreal_papyrus_oai` | Univ. Montréal • Papyrus | `OaiPmhProvider` | French Libraries | fr, en | PDF, HTML | Open Access | Functional |
| 222 | `usherbrooke_oai` | Univ. Sherbrooke • Savoirs | `OaiPmhProvider` | French Libraries | fr, en | PDF, HTML | Open Access | Functional |
| 223 | `inrs_espace_oai` | INRS • Espace INRS (Québec) | `OaiPmhProvider` | French Libraries | fr, en | PDF, HTML | Open Access | Functional |
| 224 | `uqo_di_oai` | UQO • Dépôt Institutionnel | `OaiPmhProvider` | French Libraries | fr, en | PDF, HTML | Open Access | Functional |
| 225 | `concordia_spectrum_oai` | Concordia • Spectrum Archive | `OaiPmhProvider` | Academic Research & Theses | en, fr | PDF, HTML | Open Access | Functional |
| 226 | `teluq_rlibre_oai` | TÉLUQ • R-Libre Open Archive | `OaiPmhProvider` | French Libraries | fr, en | PDF, HTML | Open Access | Functional |
| 227 | `enap_espace_oai` | ENAP • Espace Public (FR) | `OaiPmhProvider` | French Libraries | fr, en | PDF, HTML | Open Access | Functional |
| 228 | `uqar_semaphore_oai` | UQAR • Sémaphore (Québec) | `OaiPmhProvider` | French Libraries | fr, en | PDF, HTML | Open Access | Functional |
| 229 | `yorku_yorkspace_oai` | York Univ. • YorkSpace (CA) | `OaiPmhProvider` | Academic Research & Theses | en, fr | PDF, HTML | Open Access | Functional |
| 230 | `saint_marys_oai` | Saint Mary's Univ. • Library2 | `OaiPmhProvider` | Academic Research & Theses | en, fr | PDF, HTML | Open Access | Functional |
| 231 | `gh_think_os` | Think OS (Allen Downey PDF) | `GitHubCatalogProvider` | CS & Programming | en | PDF | Open Access | Functional |
| 232 | `gh_think_bayes2` | Think Bayes 2 (Allen Downey) | `GitHubCatalogProvider` | Mathematics & Statistics | en | PDF | Open Access | Functional |
| 233 | `gh_think_dsp` | Think DSP (Signal Processing) | `GitHubCatalogProvider` | Science & Engineering | en | PDF | Open Access | Functional |
| 234 | `gh_think_complexity2` | Think Complexity 2 (Allen Downey) | `GitHubCatalogProvider` | CS & Programming | en | PDF | Open Access | Functional |
| 235 | `gh_sicp_pdf` | SICP • Structure & Interpretation PDF | `GitHubCatalogProvider` | CS & Programming | en | PDF | Open Access | Functional |
| 236 | `gh_fastbook` | Fastbook • Deep Learning for Coders | `GitHubCatalogProvider` | CS & Programming | en | PDF, EPUB, HTML | Open Access | Functional |
| 237 | `gh_jakevdp_pds` | Python Data Science Handbook | `GitHubCatalogProvider` | CS & Programming | en | PDF, EPUB, HTML | Open Access | Functional |
| 238 | `gh_bayes_hackers` | Bayesian Methods for Hackers | `GitHubCatalogProvider` | Mathematics & Statistics | en | PDF, EPUB, HTML | Open Access | Functional |
| 239 | `gh_rougier_sciviz` | Scientific Visualization • Python | `GitHubCatalogProvider` | CS & Programming | en | PDF, EPUB, HTML | Open Access | Functional |
| 240 | `gh_system_design` | System Design Primer (CS) | `GitHubCatalogProvider` | CS & Programming | en | PDF, EPUB, HTML | Open Access | Functional |
| 241 | `gh_coding_interview` | Coding Interview University (CS) | `GitHubCatalogProvider` | CS & Programming | en | PDF, EPUB, HTML | Open Access | Functional |
| 242 | `gh_ossu_math` | OSSU Mathematics Curriculum | `GitHubCatalogProvider` | Mathematics & Statistics | en | PDF, EPUB, HTML | Open Access | Functional |
| 243 | `gh_ossu_bioinfo` | OSSU Bioinformatics Curriculum | `GitHubCatalogProvider` | Science & Engineering | en | PDF, EPUB, HTML | Open Access | Functional |
| 244 | `gh_mikeroyal_ml` | Machine Learning Open Guide | `GitHubCatalogProvider` | CS & Programming | en | PDF, EPUB, HTML | Open Access | Functional |
| 245 | `gh_probml_book` | Probabilistic Machine Learning (Kevin Murphy) | `GitHubCatalogProvider` | Mathematics & Statistics | en | PDF, EPUB, HTML | Open Access | Functional |
| 246 | `gh_kalman_filters` | Kalman & Bayesian Filters in Python | `GitHubCatalogProvider` | Science & Engineering | en | PDF, EPUB, HTML | Open Access | Functional |
| 247 | `gh_stat_rethinking` | Statistical Rethinking 2024 | `GitHubCatalogProvider` | Mathematics & Statistics | en | PDF, EPUB, HTML | Open Access | Functional |
| 248 | `gh_mit_6824` | MIT 6.824 Distributed Systems | `GitHubCatalogProvider` | CS & Programming | en | PDF, EPUB, HTML | Open Access | Functional |
| 249 | `gh_linux_insides` | Linux Insides (Kernel Book) | `GitHubCatalogProvider` | CS & Programming | en | PDF, EPUB, HTML | Open Access | Functional |
| 250 | `gh_clean_code_py` | Clean Code in Python | `GitHubCatalogProvider` | CS & Programming | en | PDF, EPUB, HTML | Open Access | Functional |
| 251 | `gh_awesome_bioinfo` | Awesome Bioinformatics Books | `GitHubCatalogProvider` | Science & Engineering | en | PDF, EPUB, HTML | Open Access | Functional |
| 252 | `columbia_ac_oai` | Columbia Univ. • Academic Commons | `OaiPmhProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 253 | `osu_kb_oai` | Ohio State • Knowledge Bank | `OaiPmhProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 254 | `umn_conservancy_oai` | Univ. Minnesota • Conservancy | `OaiPmhProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 255 | `ntu_dr_oai` | NTU Singapore • DR-NTU | `OaiPmhProvider` | Science & Engineering | en | PDF, HTML | Open Access | Functional |
| 256 | `nus_scholarbank_oai` | NUS • ScholarBank (Singapore) | `OaiPmhProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 257 | `imperial_spiral_oai` | Imperial College • Spiral (UK) | `OaiPmhProvider` | Science & Engineering | en | PDF, HTML | Open Access | Functional |
| 258 | `utrecht_dspace_oai` | Utrecht Univ. • Theses Archive | `OaiPmhProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 259 | `ugd_mk_oai` | Goce Delčev Univ. • Repository | `OaiPmhProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 260 | `humboldt_edoc_oai` | Humboldt Univ. Berlin • edoc | `OaiPmhProvider` | History & Humanities | de, en | PDF, HTML | Open Access | Functional |
| 261 | `ub_freiburg_oai` | Univ. Freiburg • FreiDok plus | `OaiPmhProvider` | Academic Research & Theses | de, en | PDF, HTML | Open Access | Functional |
| 262 | `padova_research_oai` | Univ. Padova • Research Archive | `OaiPmhProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 263 | `polito_porto_oai` | Politecnico di Torino • PORTO | `OaiPmhProvider` | Science & Engineering | en | PDF, HTML | Open Access | Functional |
| 264 | `polimi_iris_oai` | Politecnico di Milano • IRIS | `OaiPmhProvider` | Science & Engineering | en | PDF, HTML | Open Access | Functional |
| 265 | `upm_oa_oai` | UPM Madrid • Archivo Digital | `OaiPmhProvider` | Science & Engineering | es, en | PDF, HTML | Open Access | Functional |
| 266 | `uct_open_oai` | Univ. Cape Town • OpenUCT | `OaiPmhProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 267 | `dialnet_oai` | Dialnet • Hispanic Open Index | `OaiPmhProvider` | History & Humanities | es, en, fr | HTML | Open Access | Search-Only |
| 268 | `tdx_cat_oai` | TDX • Catalan Open Theses | `OaiPmhProvider` | Academic Research & Theses | es, en | PDF, HTML | Open Access | Functional |
| 269 | `ddd_uab_oai` | UAB Barcelona • DDD Repository | `OaiPmhProvider` | Academic Research & Theses | es, en | PDF, HTML | Open Access | Functional |
| 270 | `buleria_unileon_oai` | Univ. León • BULERIA Open | `OaiPmhProvider` | Academic Research & Theses | es, en | PDF, HTML | Open Access | Functional |
| 271 | `digibug_ugr_oai` | Univ. Granada • DIGIBUG | `OaiPmhProvider` | History & Humanities | es, en, ar | PDF, HTML | Open Access | Functional |
| 272 | `bielefeld_pub_oai` | Bielefeld Univ. • PUB Archive | `OaiPmhProvider` | Academic Research & Theses | de, en | PDF, HTML | Open Access | Functional |
| 273 | `konstanz_kops_oai` | Univ. Konstanz • KOPS Archive | `OaiPmhProvider` | Academic Research & Theses | de, en | PDF, HTML | Open Access | Functional |
| 274 | `fuberlin_refubium_oai` | FU Berlin • Refubium Archive | `OaiPmhProvider` | Academic Research & Theses | de, en, ar | PDF, HTML | Open Access | Functional |
| 275 | `potsdam_publishup_oai` | Univ. Potsdam • PublishUP | `OaiPmhProvider` | Open Textbooks & Education | de, en | PDF, HTML | Open Access | Functional |
| 276 | `griffith_oai` | Griffith Univ. • Research (AU) | `OaiPmhProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 277 | `unl_digitalcommons_oai` | Univ. Nebraska • DigitalCommons | `OaiPmhProvider` | Open Textbooks & Education | en | PDF, HTML | Open Access | Functional |
| 278 | `mtu_digitalcommons_oai` | Michigan Tech • DigitalCommons | `OaiPmhProvider` | Science & Engineering | en | PDF, HTML | Open Access | Functional |
| 279 | `smu_ink_oai` | SMU • InK Repository (Singapore) | `OaiPmhProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 280 | `missouri_mospace_oai` | Univ. Missouri • MOspace | `OaiPmhProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 281 | `wayne_digitalcommons_oai` | Wayne State • DigitalCommons | `OaiPmhProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 282 | `uky_uknowledge_oai` | Univ. Kentucky • UKnowledge | `OaiPmhProvider` | Open Textbooks & Education | en | PDF, HTML | Open Access | Functional |
| 283 | `wustl_openscholar_oai` | WashU St. Louis • OpenScholar | `OaiPmhProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 284 | `clemson_tigerprints_oai` | Clemson Univ. • TigerPrints | `OaiPmhProvider` | Science & Engineering | en | PDF, HTML | Open Access | Functional |
| 285 | `ucf_stars_oai` | UCF • STARS Repository | `OaiPmhProvider` | Science & Engineering | en | PDF, HTML | Open Access | Functional |
| 286 | `pdx_scholar_oai` | Portland State • PDXScholar | `OaiPmhProvider` | Open Textbooks & Education | en | PDF, HTML | Open Access | Functional |
| 287 | `calpoly_digitalcommons_oai` | Cal Poly • DigitalCommons | `OaiPmhProvider` | Science & Engineering | en | PDF, HTML | Open Access | Functional |
| 288 | `unt_digitallib_oai` | UNT • Digital Library (Texas) | `OaiPmhProvider` | History & Humanities | en | PDF, HTML | Open Access | Functional |
| 289 | `usu_digitalcommons_oai` | Utah State • DigitalCommons | `OaiPmhProvider` | Open Textbooks & Education | en | PDF, HTML | Open Access | Functional |
| 290 | `mst_scholarsmine_oai` | Missouri S&T • Scholars' Mine | `OaiPmhProvider` | Science & Engineering | en | PDF, HTML | Open Access | Functional |
| 291 | `purdue_epubs_oai` | Purdue Univ. • e-Pubs | `OaiPmhProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 292 | `byu_scholars_oai` | BYU • ScholarsArchive | `OaiPmhProvider` | Academic Research & Theses | en, ar, fr | PDF, HTML | Open Access | Functional |
| 293 | `uri_digitalcommons_oai` | Univ. Rhode Island • DigitalCommons | `OaiPmhProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 294 | `sjsu_scholarworks_oai` | San José State • ScholarWorks | `OaiPmhProvider` | CS & Programming | en | PDF, HTML | Open Access | Functional |
| 295 | `gvsu_scholarworks_oai` | Grand Valley • ScholarWorks | `OaiPmhProvider` | Open Textbooks & Education | en | PDF, HTML | Open Access | Functional |
| 296 | `csuohio_engaged_oai` | Cleveland State • EngagedScholarship | `OaiPmhProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 297 | `wright_corescholar_oai` | Wright State • CORE Scholar | `OaiPmhProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 298 | `usm_aquila_oai` | Southern Miss • Aquila | `OaiPmhProvider` | History & Humanities | en | PDF, HTML | Open Access | Functional |
| 299 | `uconn_opencommons_oai` | Univ. Connecticut • OpenCommons | `OaiPmhProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 300 | `rit_scholarworks_oai` | RIT • ScholarWorks | `OaiPmhProvider` | CS & Programming | en | PDF, HTML | Open Access | Functional |

### L. 400-Source Expansion — Arabic/MENA & Francophone Universities, Open Textbooks, GraphQL/Elastic/OPDS, Islamic Heritage, GitHub STEM & Global OAI Archives (#301–#400)
| # | ID | Name | Adapter | Primary Category | Languages | Formats | Access | Status |
|---|---|---|---|---|---|---|---|---|
| 301 | `wellcome_collection` | Wellcome Collection Open Library | `ExpansionRestProvider` | History & Humanities | en, fr, ar | HTML | Open Access | Search-Only |
| 302 | `oersi_oer` | OERSI • Open Educational Resources | `ExpansionRestProvider` | Open Textbooks & Education | en, de, fr | PDF, EPUB, HTML | Open Access | Functional |
| 303 | `thoth_open_books` | Thoth • Open Access Book Metadata | `ExpansionRestProvider` | Academic Research & Theses | en | HTML | Open Access | Search-Only |
| 304 | `libris_sweden_xsearch` | LIBRIS Sweden • National Library | `ExpansionRestProvider` | General & Multidisciplinary | sv, en, fr, de | HTML | Open Access | Search-Only |
| 305 | `ebooksgratuits_opds` | Ebooks Libres & Gratuits (FR) | `OpdsPublicProvider` | Literature & Public Domain | fr | EPUB, PDF | Public Domain | Functional |
| 306 | `quran_fawaz_editions` | Quran Translations Index • 90+ Langs | `ExpansionRestProvider` | Islamic Studies & Heritage | ar, en, fr, es, de, tr, fa | TXT, HTML | Public Domain | Functional |
| 307 | `equran_id_v2` | EQuran.id v2 • القرآن الكريم | `ExpansionRestProvider` | Islamic Studies & Heritage | ar | TXT, HTML | Open Access | Functional |
| 308 | `hisn_muslim_ar` | Hisn al-Muslim • حصن المسلم | `ExpansionRestProvider` | Islamic Studies & Heritage | ar | TXT, HTML | Free | Functional |
| 309 | `kennesaw_alg_oai` | Kennesaw State • Open Textbooks & OER | `OaiPmhProvider` | Open Textbooks & Education | en | PDF, HTML | Open Access | Functional |
| 310 | `wikibooks_nl` | Wikiboeken (Nederlands) | `MediaWikiBookProvider` | Open Textbooks & Education | nl | HTML | Open Access | Functional |
| 311 | `wikibooks_uk` | Вікіпідручник (Українська) | `MediaWikiBookProvider` | Open Textbooks & Education | uk | HTML | Open Access | Functional |
| 312 | `wikibooks_ja` | ウィキブックス (日本語) | `MediaWikiBookProvider` | Open Textbooks & Education | ja | HTML | Open Access | Functional |
| 313 | `wikiversity_pt` | Wikiversidade (Português) | `MediaWikiBookProvider` | Open Textbooks & Education | pt | HTML | Open Access | Functional |
| 314 | `wikiversity_it` | Wikiversità (Italiano) | `MediaWikiBookProvider` | Open Textbooks & Education | it | HTML | Open Access | Functional |
| 315 | `boumerdes_dz_oai` | Univ. Boumerdès • UMBB DSpace (DZ) | `ExpansionRestProvider` | Science & Engineering | fr, ar, en | HTML | Open Access | Search-Only |
| 316 | `usthb_dz_oai` | USTHB Algiers • DSpace Archive (DZ) | `OaiPmhProvider` | Science & Engineering | fr, ar, en | HTML | Open Access | Search-Only |
| 317 | `setif1_dz_oai` | Univ. Sétif 1 • Ferhat Abbas Archive | `ExpansionRestProvider` | Science & Engineering | fr, ar, en | HTML | Open Access | Search-Only |
| 318 | `laghouat_dz_oai` | Univ. Laghouat • DSpace Archive (DZ) | `OaiPmhProvider` | Arabic Libraries | ar, fr, en | HTML | Open Access | Search-Only |
| 319 | `eloued_dz_oai` | Univ. El Oued • Open Archives (DZ) | `ExpansionRestProvider` | Arabic Libraries | ar, fr, en | HTML | Open Access | Search-Only |
| 320 | `barika_dz_oai` | Univ. Barika • DSpace Archive (DZ) | `OaiPmhProvider` | Arabic Libraries | ar, fr | HTML | Open Access | Search-Only |
| 321 | `oran1_dz_oai` | Univ. Oran 1 • Ahmed Ben Bella (DZ) | `OaiPmhProvider` | Arabic Libraries | ar, fr, en | HTML | Open Access | Search-Only |
| 322 | `annaba_dz_oai` | Univ. Annaba • Badji Mokhtar (DZ) | `OaiPmhProvider` | Arabic Libraries | fr, ar, en | HTML | Open Access | Search-Only |
| 323 | `ummto_tizi_oai` | Univ. Tizi Ouzou • UMMTO DSpace (DZ) | `OaiPmhProvider` | French Libraries | fr, ar, en | HTML | Open Access | Search-Only |
| 324 | `esi_sba_oai` | ESI Sidi Bel Abbès • CS Repository | `OaiPmhProvider` | CS & Programming | fr, en, ar | HTML | Open Access | Search-Only |
| 325 | `toubkal_imist_oai` | IMIST Morocco • Toubkal National | `ExpansionRestProvider` | Arabic Libraries | fr, ar, en | HTML | Open Access | Search-Only |
| 326 | `univ_usto_ds7` | USTO-MB Oran • DSpace Repository (DZ) | `ExpansionRestProvider` | Science & Engineering | fr, ar, en | PDF, EPUB, TXT, HTML | Open Access | Functional |
| 327 | `esi_algiers_ds7` | ESI Algiers • Oued Smar Repository (DZ) | `ExpansionRestProvider` | CS & Programming | fr, en, ar | HTML | Open Access | Search-Only |
| 328 | `univ_blida2_ds7` | Univ. Blida 2 • Lounici Ali DSpace (DZ) | `ExpansionRestProvider` | Arabic Libraries | ar, fr, en | HTML | Open Access | Search-Only |
| 329 | `ens_kouba_ds7` | ENS Kouba Algiers • DSpace (DZ) | `ExpansionRestProvider` | Arabic Libraries | ar, fr, en | HTML | Open Access | Search-Only |
| 330 | `mosta_dz_ds7` | Univ. Mostaganem • E-Biblio DSpace (DZ) | `ExpansionRestProvider` | Arabic Libraries | ar, fr, en | HTML | Open Access | Search-Only |
| 331 | `lau_lebanon_oai` | LAU • Lebanese American Univ. (LB) | `OaiPmhProvider` | Arabic Libraries | en, ar | HTML | Open Access | Search-Only |
| 332 | `unige_archive_oai` | Univ. Genève • Archive Ouverte (CH) | `OaiPmhProvider` | French Libraries | fr, en | HTML | Open Access | Search-Only |
| 333 | `unibe_boris_oai` | Univ. Bern • BORIS Portal (CH) | `OaiPmhProvider` | Academic Research & Theses | de, fr, en | HTML | Open Access | Search-Only |
| 334 | `uzh_zora_oai` | Univ. Zurich • ZORA Archive (CH) | `OaiPmhProvider` | Academic Research & Theses | de, en | PDF, HTML | Open Access | Functional |
| 335 | `cirad_agritrop_oai` | CIRAD • Agritrop (France) | `OaiPmhProvider` | French Libraries | fr, en | PDF, HTML | Open Access | Functional |
| 336 | `ifremer_archimer_oai` | Ifremer • Archimer (France) | `OaiPmhProvider` | French Libraries | fr, en | PDF, HTML | Open Access | Functional |
| 337 | `umons_orbi_oai` | UMONS • ORBi Repository (Belgium) | `OaiPmhProvider` | French Libraries | fr, en | PDF, HTML | Open Access | Functional |
| 338 | `uqtr_cognitio_oai` | UQTR • Cognitio Archive (Québec) | `OaiPmhProvider` | French Libraries | fr, en | PDF, HTML | Open Access | Functional |
| 339 | `uqac_constellation_oai` | UQAC • Constellation (Québec) | `OaiPmhProvider` | French Libraries | fr, en | PDF, HTML | Open Access | Functional |
| 340 | `uqat_deposit_oai` | UQAT • Depositum Archive (Québec) | `OaiPmhProvider` | French Libraries | fr, en | PDF, HTML | Open Access | Functional |
| 341 | `ugent_biblio_oai` | Ghent Univ. • Biblio Archive (BE) | `ExpansionRestProvider` | Academic Research & Theses | en, fr, nl | HTML | Open Access | Search-Only |
| 342 | `kuleuven_lirias_oai` | KU Leuven • Lirias Archive (BE) | `OaiPmhProvider` | Academic Research & Theses | en, fr | HTML | Open Access | Search-Only |
| 343 | `mcgill_scholaris_oai` | McGill Univ. • eScholarship (CA) | `OaiPmhProvider` | Academic Research & Theses | en, fr | HTML | Open Access | Search-Only |
| 344 | `athabasca_dt_oai` | Athabasca Univ. • AUSpace (Canada) | `ExpansionRestProvider` | Open Textbooks & Education | en | HTML | Open Access | Search-Only |
| 345 | `gh_mml_book` | Mathematics for Machine Learning | `GitHubCatalogProvider` | Mathematics & Statistics | en | PDF | Open Access | Functional |
| 346 | `gh_d2l_en` | Dive into Deep Learning (D2L.ai) | `GitHubCatalogProvider` | CS & Programming | en | PDF, HTML | Open Access | Functional |
| 347 | `gh_hott_book` | Homotopy Type Theory (HoTT Book) | `GitHubCatalogProvider` | Mathematics & Statistics | en | PDF, HTML | Open Access | Functional |
| 348 | `gh_pro_git` | Pro Git (2nd Edition Open Book) | `GitHubCatalogProvider` | CS & Programming | en | PDF, EPUB, HTML | Open Access | Functional |
| 349 | `gh_rust_book` | The Rust Programming Language | `GitHubCatalogProvider` | CS & Programming | en | HTML | Open Access | Functional |
| 350 | `gh_crafting_interpreters` | Crafting Interpreters (Nystrom) | `GitHubCatalogProvider` | CS & Programming | en | HTML | Open Access | Functional |
| 351 | `gh_open_data_structures` | Open Data Structures (Pat Morin) | `GitHubCatalogProvider` | CS & Programming | en | PDF, HTML | Open Access | Functional |
| 352 | `gh_book_of_proof` | Book of Proof (Richard Hammack) | `GitHubCatalogProvider` | Mathematics & Statistics | en | PDF | Open Access | Functional |
| 353 | `gh_ctfp_pdf` | Category Theory for Programmers (PDF) | `GitHubCatalogProvider` | Mathematics & Statistics | en | PDF | Open Access | Functional |
| 354 | `gh_eloquent_js` | Eloquent JavaScript (4th Ed.) | `GitHubCatalogProvider` | CS & Programming | en | PDF, EPUB, HTML | Open Access | Functional |
| 355 | `gh_jeff_algorithms` | Algorithms (Jeff Erickson) | `GitHubCatalogProvider` | CS & Programming | en | PDF | Open Access | Functional |
| 356 | `gh_modsimpy` | Modeling & Simulation in Python | `GitHubCatalogProvider` | Science & Engineering | en | HTML | Open Access | Functional |
| 357 | `gh_cphb_book` | Competitive Programmer's Handbook | `GitHubCatalogProvider` | CS & Programming | en | PDF | Open Access | Functional |
| 358 | `caltech_authors_oai` | CaltechAUTHORS • Open Archive | `OaiPmhProvider` | Science & Engineering | en | HTML | Open Access | Search-Only |
| 359 | `cornell_ecommons_oai` | Cornell Univ. • eCommons Archive | `OaiPmhProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 360 | `vt_vtechworks_oai` | Virginia Tech • VTechWorks | `OaiPmhProvider` | Science & Engineering | en | PDF, HTML | Open Access | Functional |
| 361 | `aalto_doc_oai` | Aalto Univ. • Aaltodoc (Finland) | `OaiPmhProvider` | Science & Engineering | en | PDF, HTML | Open Access | Functional |
| 362 | `open_univ_oro_oai` | The Open Univ. • ORO Archive (UK) | `OaiPmhProvider` | English Libraries | en | PDF, HTML | Open Access | Functional |
| 363 | `anu_open_oai` | ANU • Open Research (Australia) | `OaiPmhProvider` | English Libraries | en | PDF, HTML | Open Access | Functional |
| 364 | `ualberta_era_oai` | Univ. Alberta • ERA Archive (CA) | `OaiPmhProvider` | English Libraries | en | HTML | Open Access | Search-Only |
| 365 | `tamu_oaktrust_oai` | Texas A&M • OAKTrust Archive | `OaiPmhProvider` | Academic Research & Theses | en | HTML | Open Access | Search-Only |
| 366 | `galileo_oer_oai` | GALILEO Open Learning Materials | `OaiPmhProvider` | Open Textbooks & Education | en | PDF, HTML | Open Access | Functional |
| 367 | `odu_digitalcommons_oai` | Old Dominion • ODU DigitalCommons | `OaiPmhProvider` | English Libraries | en | PDF, HTML | Open Access | Functional |
| 368 | `canterbury_uc_oai` | Univ. Canterbury • UC Research (NZ) | `OaiPmhProvider` | English Libraries | en | HTML | Open Access | Search-Only |
| 369 | `ewu_dc_oai` | Eastern Washington • EWU Digital Commons | `OaiPmhProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 370 | `loyola_ecommons_oai` | Loyola Chicago • eCommons Archive | `OaiPmhProvider` | History & Humanities | en | PDF, HTML | Open Access | Functional |
| 371 | `niu_huskie_oai` | NIU • Huskie Commons Repository | `OaiPmhProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 372 | `wmich_sw_oai` | Western Michigan • ScholarWorks | `OaiPmhProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 373 | `utrgv_sw_oai` | UTRGV • ScholarWorks Archive | `OaiPmhProvider` | Science & Engineering | en, es | PDF, HTML | Open Access | Functional |
| 374 | `colby_dc_oai` | Colby College • Digital Commons | `OaiPmhProvider` | English Libraries | en | PDF, HTML | Open Access | Functional |
| 375 | `und_commons_oai` | Univ. North Dakota • UND Commons | `OaiPmhProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 376 | `georgiasouthern_dc_oai` | Georgia Southern • Digital Commons | `OaiPmhProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 377 | `sdstate_openprairie_oai` | South Dakota State • Open PRAIRIE | `OaiPmhProvider` | Science & Engineering | en | PDF, HTML | Open Access | Functional |
| 378 | `rowan_rdw_oai` | Rowan Univ. • Rowan Digital Works | `OaiPmhProvider` | English Libraries | en | PDF, HTML | Open Access | Functional |
| 379 | `trinity_dc_oai` | Trinity Univ. • Digital Commons | `OaiPmhProvider` | History & Humanities | en | PDF, HTML | Open Access | Functional |
| 380 | `bridgew_vc_oai` | Bridgewater State • Virtual Commons | `OaiPmhProvider` | English Libraries | en | PDF, HTML | Open Access | Functional |
| 381 | `uno_sw_oai` | Univ. New Orleans • ScholarWorks | `OaiPmhProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 382 | `pacific_sc_oai` | Univ. of the Pacific • Scholarly Commons | `OaiPmhProvider` | English Libraries | en | PDF, HTML | Open Access | Functional |
| 383 | `utc_scholar_oai` | UT Chattanooga • UTC Scholar | `OaiPmhProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 384 | `scu_scholarcommons_oai` | Santa Clara Univ. • Scholar Commons | `OaiPmhProvider` | CS & Programming | en | PDF, HTML | Open Access | Functional |
| 385 | `valpo_dc_oai` | Valparaiso Univ. • ValpoScholar | `OaiPmhProvider` | History & Humanities | en | PDF, HTML | Open Access | Functional |
| 386 | `unh_scholars_oai` | Univ. New Hampshire • Scholars Repository | `OaiPmhProvider` | Science & Engineering | en | PDF, HTML | Open Access | Functional |
| 387 | `erau_commons_oai` | Embry-Riddle • Scholarly Commons | `OaiPmhProvider` | Science & Engineering | en | PDF, HTML | Open Access | Functional |
| 388 | `memphis_dc_oai` | Univ. Memphis • Digital Commons | `OaiPmhProvider` | History & Humanities | en | PDF, HTML | Open Access | Functional |
| 389 | `spu_dc_oai` | Seattle Pacific • Digital Commons | `OaiPmhProvider` | English Libraries | en | PDF, HTML | Open Access | Functional |
| 390 | `uark_sw_oai` | Univ. Arkansas • ScholarWorks@UARK | `OaiPmhProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 391 | `liberty_dc_oai` | Liberty Univ. • Scholars Crossing | `OaiPmhProvider` | History & Humanities | en | PDF, HTML | Open Access | Functional |
| 392 | `strathclyde_oai` | Univ. Strathclyde • Strathprints (UK) | `OaiPmhProvider` | Science & Engineering | en | PDF, HTML | Open Access | Functional |
| 393 | `wikisource_ja` | ウィキソース (日本語) | `MediaWikiBookProvider` | Literature & Public Domain | ja | HTML | Public Domain | Functional |
| 394 | `wikisource_ko` | 위키문헌 (한국어) | `MediaWikiBookProvider` | Literature & Public Domain | ko | HTML | Public Domain | Functional |
| 395 | `wikisource_nl` | Wikisource (Nederlands) | `MediaWikiBookProvider` | Literature & Public Domain | nl | HTML | Public Domain | Functional |
| 396 | `wikisource_sv` | Wikisource (Svenska) | `MediaWikiBookProvider` | Literature & Public Domain | sv | HTML | Public Domain | Functional |
| 397 | `wikisource_uk` | Вікіджерела (Українська) | `MediaWikiBookProvider` | Literature & Public Domain | uk | HTML | Public Domain | Functional |
| 398 | `wikisource_la` | Vicifons (Latina) | `MediaWikiBookProvider` | Literature & Public Domain | la | HTML | Public Domain | Functional |
| 399 | `wikisource_ca` | Viquitexts (Català) | `MediaWikiBookProvider` | Literature & Public Domain | ca | HTML | Public Domain | Functional |
| 400 | `wikiversity_ru` | Викиверситет (Русский) | `MediaWikiBookProvider` | Open Textbooks & Education | ru | HTML | Open Access | Functional |

### M. Mathematics & Bibm@th Expansion (#401–#414)
| # | ID | Name | Adapter | Primary Category | Languages | Formats | Access | Status |
|---|---|---|---|---|---|---|---|---|
| 401 | `bibmath_net` | Bibm@th • Ressources Mathématiques (19 sections, 3,513 items; `/trans/` HTTP 500 excluded) | `BibMathProvider` | Mathematics & Statistics | fr | PDF, HTML | Open Access | Functional |
| 402 | `oeis_sequences` | OEIS • Integer Sequences | `MathCatalogProvider` | Mathematics & Statistics | en | HTML | Open Access | Search-Only |
| 403 | `culturemath_ens` | CultureMath • ENS Paris (FR) | `MathCatalogProvider` | Mathematics & Statistics | fr | HTML | Open Access | Functional |
| 404 | `dlmf_nist` | NIST DLMF • Mathematical Functions | `MathCatalogProvider` | Mathematics & Statistics | en | HTML | Public Domain | Functional |
| 405 | `pauls_math_notes` | Paul's Online Math Notes | `MathCatalogProvider` | Mathematics & Statistics | en | HTML | Free | Functional |
| 406 | `openlogic_project` | Open Logic Project | `MathCatalogProvider` | Mathematics & Statistics | en | PDF | Open Access | Functional |
| 407 | `milne_math_notes` | J.S. Milne • Algebra & Number Theory | `MathCatalogProvider` | Mathematics & Statistics | en | PDF | Free | Functional |
| 408 | `axler_math_books` | Sheldon Axler • Open Math Books | `MathCatalogProvider` | Mathematics & Statistics | en | PDF | Open Access | Functional |
| 409 | `boyd_stanford_math` | Boyd (Stanford) • Optimization & Linear Algebra | `MathCatalogProvider` | Mathematics & Statistics | en | PDF | Open Access | Functional |
| 410 | `jirka_lebl_math` | Jiří Lebl • Analysis & Diffy Qs | `MathCatalogProvider` | Mathematics & Statistics | en | PDF | Open Access | Functional |
| 411 | `discrete_math_open` | Discrete Mathematics • Open Textbook | `MathCatalogProvider` | Mathematics & Statistics | en | PDF, HTML | Open Access | Functional |
| 412 | `stitz_zeager_math` | Stitz-Zeager • Algebra & Precalculus | `MathCatalogProvider` | Mathematics & Statistics | en | PDF | Open Access | Functional |
| 413 | `stacks_project` | Columbia • Stacks Project | `MathCatalogProvider` | Mathematics & Statistics | en | PDF, HTML | Open Access | Functional |
| 414 | `evan_chen_napkin` | Evan Chen • Infinitely Large Napkin | `MathCatalogProvider` | Mathematics & Statistics | en | PDF | Free | Functional |

---

## 4. Dropped / Excluded Sources (Honest Verification Audit — 71 Canonical Records)

| # | Source | Endpoint / Domain / Probe | Reason Excluded |
|---:|---|---|---|
| 1 | Gallica (BnF) & BnF Catalogue SRU | `gallica.bnf.fr` | HTTP 403 anti-bot challenge / DNS blocked on automated mobile API requests |
| 2 | data.bnf.fr | `data.bnf.fr` | HTTP 403 Forbidden from server |
| 3 | AIM Open Textbook Initiative | `aimath.org` | Static HTML catalog only; no JSON, OPDS, or OAI API |
| 4 | Standard Ebooks OPDS / Atom Feed | `standardebooks.org/feeds/opds` | HTTP 401 Patron-only Basic Auth; integrated public `standard_ebooks_gh` GitHub API instead |
| 5 | Noor Book / Kotobati | `noor-book.com` | Cloudflare HTML challenge; no official public API |
| 6 | Sunnah.com API | `api.sunnah.com` | Requires developer `X-API-Key`; substituted with open `hadeethenc_api` and `hadith_api` |
| 7 | Dorar.net Encyclopedia | `dorar.net/dorar_api.json` | HTTP 403 Forbidden on mobile API endpoint |
| 8 | Al-Maktaba Al-Shamela | `shamela.ws` | No official unauthenticated REST API; integrated classical corpus via `turath_classical` |
| 9 | Al-Waqfeya | `waqfeya.net` | Static HTML behind Cloudflare protection; public-domain works indexed on `internet_archive` |
| 10 | LibreTexts | `libretexts.org` | No unified public search JSON/OPDS endpoint returning open book downloads |
| 11 | DOAJ | `doaj.org/api/search/articles` | Article-level index rather than full digital books/monographs |
| 12 | Europeana / DPLA / BHL REST API | `api.europeana.eu` / `api.dp.la` | Restricted: require developer API keys prior to querying; BHL integrated via open OAI-PMH (`bhl_oai`) |
| 13 | OpenReview / UCL Press / OpenLearn / OER Commons | `api2.openreview.net` | HTTP 403 Forbidden on unauthenticated automated queries |
| 14 | BASE Bielefeld / Warwick WRAP | `api.base-search.net` | Timed out repeatedly during live verification probes (rejected ID: `warwick_wrap_oai`) |
| 15 | UBC cIRcle OAI | `open.library.ubc.ca` | Returned CSS/HTML wrapper instead of OAI-PMH 2.0 XML (rejected ID: `ubc_circle_oai`) |
| 16 | NIST Publications OAI | `www.nist.gov/oai/request` | HTTP 404 Not Found on OAI endpoint (rejected ID: `nist_gov_oai`) |
| 17 | Athabasca / uOttawa Press WP Feeds | `www.aupress.ca/wp-json/wp/v2/posts` | Returned placeholder Lorem Ipsum posts instead of actual catalog items (rejected IDs: `athabasca_up`, `uottawa_press`) |
| 18 | Feedbooks / ManyBooks | `manybooks.net` | Proprietary web catalogs / authentication walls |
| 19 | Kindle / Storytel / Abjjad / Everand | Commercial storefronts | DRM-restricted closed ecosystems without public APIs |
| 20 | Internet Archive Readium OPDS | `archive.org/services/opds/catalog` | Consolidated into `internet_archive` to maintain zero duplicate catalog entries (rejected ID: `internet_archive_opds`) |
| 21 | ShareOK OAI-PMH (Univ. Oklahoma) | `shareok.org/oai/request` | HTTP 403 Forbidden on automated OAI-PMH probe (rejected ID: `shareok_oai`) |
| 22 | `j2kun/linear-algebra-notes` (GitHub) | `github.com/j2kun/linear-algebra-notes` | HTTP 404 Not Found on README endpoint; replaced with verified `gh_probml_book` (rejected ID: `gh_linear_algebra_j2kun`) |
| 23 | `AllenDowney/ThinkJava2` (GitHub) | `github.com/AllenDowney/ThinkJava2` | HTTP 404 Not Found on README endpoint during live probe (rejected ID: `gh_think_java2`) |
| 24 | Awesome Philosophy (GitHub) | GitHub probe (`gh_awesome_philosophy`) | Excluded during verification audit; philosophy covered by `philarchive_oai`, `philpapers_oai`, `iep_philosophy_wp`, and `sep_stanford_rss` |
| 25 | Teach Yourself CS (GitHub) | GitHub probe (`gh_teach_yourself_cs`) | Excluded during verification audit; open CS covered by `ossu_cs`, `gh_cs_courses`, `gh_coding_interview`, and Stanford/MIT catalogs |
| 26 | Faded Page | `www.fadedpage.com` | Static HTML web catalog without a public OPDS feed or REST API (rejected ID: `fadedpage_ca`) |
| 27 | Smithsonian Open Access REST API | `api.si.edu/openaccess` | Requires `api.data.gov` API key; unauthenticated open archive integrated via OAI-PMH (`si_smithsonian_oai`) |
| 28 | SunnahSource / HadithAPI.com | `sunnahsource.org` / `hadithapi.com` | Require personal API keys; open unauthenticated `quran_fawaz_editions`, `equran_id_v2`, and `hisn_muslim_ar` integrated instead |
| 29 | LillOA (Université de Lille) | `lilloa.univ-lille.fr` | Institutional archive migrated to national HAL portal; covered by `hal_books` to avoid duplicate indexing |
| 30 | UNIL SERVAL | `serval.unil.ch` | Legacy institutional archive migrated to UNIL IRIS |
| 31 | Oregon State OER (`open_oregonstate_wp`) | `https://open.oregonstate.education` | HTTP 403 WAF bot block on `/wp-json/wp/v2/posts` during live probe |
| 32 | Milne Open Textbooks (`milne_open_textbooks_wp`) | `https://milneopentextbooks.org` | HTTP read timeout on `/wp-json/wp/v2/posts` during live probe |
| 33 | Univ. of Queensland Pressbooks (`uq_pressbooks_wp`) | `https://uq.pressbooks.pub` | HTTP 403 WAF bot block on `/wp-json/wp/v2/posts` during live probe |
| 34 | eCampusOntario Pressbooks (`ecampusontario_wp`) | `https://ecampusontario.pressbooks.pub` | HTTP 403 WAF bot block on `/wp-json/wp/v2/posts` during live probe |
| 35 | Univ. of Washington Pressbooks (`uw_pressbooks_wp`) | `https://uw.pressbooks.pub` | HTTP 403 WAF bot block on `/wp-json/wp/v2/posts` during live probe |
| 36 | UMass Amherst Open Books (`openbooks_umass_wp`) | `https://openbooks.library.umass.edu` | HTTP 403 WAF bot block on `/wp-json/wp/v2/posts` during live probe |
| 37 | Wikivoyage English (`wikivoyage_en`) | `https://en.wikivoyage.org` | Travel guide wiki outside digital book/monograph library scope; replaced with Wikisource/Wikiversity |
| 38 | Wikivoyage Français (`wikivoyage_fr`) | `https://fr.wikivoyage.org` | Travel guide wiki outside digital book/monograph library scope; replaced with Wikisource/Wikiversity |
| 39 | Wikivoyage Arabic (`wikivoyage_ar`) | `https://ar.wikivoyage.org` | Travel guide wiki outside digital book/monograph library scope; replaced with Wikisource/Wikiversity |
| 40 | Univ. Constantine 1 (`umc_constantine_oai`) | `https://depot.umc.edu.dz` | HTTP 404 / unreachable OAI-PMH endpoint during live probe |
| 41 | Univ. Guelma (`guelma_dz_oai`) | `https://dspace.univ-guelma.dz` | HTTP 404 / unreachable OAI-PMH endpoint during live probe |
| 42 | Univ. Skikda (`skikda_dz_oai`) | `https://dspace.univ-skikda.dz` | DNS resolution failure during live probe |
| 43 | Univ. Béjaïa (`bejaia_dz_oai`) | `https://dspace.univ-bejaia.dz` | Connection/TLS failure on automated queries during live probe |
| 44 | Univ. Constantine 2 (`constantine2_dz_oai`) | `https://dspace.univ-constantine2.dz` | HTTP timeout during live probe |
| 45 | Qatar University QSpace (`qspace_qu_qa_oai`) | `https://qspace.qu.edu.qa` | HTTP 403 Cloudflare/bot block on OAI-PMH endpoint |
| 46 | Saudi Digital Repository (`sdl_drepo_sa_oai`) | `https://drepo.sdl.edu.sa` | HTTP timeout on OAI-PMH endpoint during live probe |
| 47 | Birzeit Univ. Fada (`fada_birzeit_oai`) | `https://fada.birzeit.edu` | HTTP 403 Forbidden on OAI-PMH endpoint during live probe |
| 48 | KAUST Repository (`kaust_sa_oai`) | `https://repository.kaust.edu.sa` | HTTP 404 Not Found on OAI-PMH endpoint during live probe |
| 49 | Islamic Univ. Gaza (`iugaza_space_oai`) | `https://iugspace.iugaza.edu.ps` | Unreachable host during live probe |
| 50 | Univ. of Jordan (`jordan_ju_oai`) | `https://eprints.ju.edu.jo` | HTTP timeout during live probe |
| 51 | Univ. Laval CorpusUL (`ulaval_corpus_oai`) | `https://corpus.ulaval.ca` | HTTP 403 Forbidden on OAI-PMH endpoint during live probe |
| 52 | Polytechnique Montréal (`polymtl_pub_oai`) | `https://publications.polymtl.ca` | HTTP 403 Forbidden on OAI-PMH endpoint during live probe |
| 53 | UCLouvain DIAL (`uclouvain_dial_oai`) | `https://dial.uclouvain.be` | HTTP 403 Forbidden on OAI-PMH endpoint during live probe |
| 54 | Carleton Univ. CURVE (`curve_carleton_oai`) | `https://curve.carleton.ca` | HTTP 404 Not Found on OAI-PMH endpoint during live probe |
| 55 | Brock Univ. Repository (`brock_dr_oai`) | `https://dr.library.brocku.ca` | HTTP 403 / SPA HTML instead of OAI-PMH XML during live probe |
| 56 | Acadia Univ. Scholar (`acadia_scholar_oai`) | `https://scholar.acadiau.ca` | HTTP 403 Forbidden on OAI-PMH endpoint during live probe |
| 57 | UIUC IDEALS (`uiuc_ideals_oai`) | `https://ideals.illinois.edu` | HTTP 403 Forbidden on OAI-PMH endpoint during live probe |
| 58 | Univ. Michigan Deep Blue (`umich_deepblue_oai`) | `https://deepblue.lib.umich.edu` | HTTP 403 Forbidden on OAI-PMH endpoint during live probe |
| 59 | NC State Repository (`ncsu_repo_oai`) | `https://repository.lib.ncsu.edu` | HTTP 404 Not Found on OAI-PMH endpoint during live probe |
| 60 | TU Delft Pure (`tudelft_pure_oai`) | `https://pure.tudelft.nl` | HTTP 403 Forbidden on OAI-PMH endpoint during live probe |
| 61 | KTH DiVA (`kth_diva_oai`) | `https://kth.diva-portal.org` | HTTP 403 Forbidden on OAI-PMH endpoint during live probe |
| 62 | UT Austin ScholarWorks (`utexas_scholarworks_oai`) | `https://repositories.lib.utexas.edu` | HTTP 403 Forbidden on OAI-PMH endpoint during live probe |
| 63 | TU Munich mediaTUM (`tum_mediatum_oai`) | `https://mediatum.ub.tum.de` | HTTP 403 Forbidden on OAI-PMH endpoint during live probe |
| 64 | QUT ePrints (`qut_eprints_oai`) | `https://eprints.qut.edu.au` | HTTP 403 Forbidden on OAI-PMH endpoint during live probe |
| 65 | Univ. Sydney (`usyd_ses_oai`) | `https://ses.library.usyd.edu.au` | HTTP timeout on OAI-PMH endpoint during live probe |
| 66 | Univ. Iowa IRO (`uiowa_iro_oai`) | `https://ir.uiowa.edu` | HTTP 403 Forbidden on OAI-PMH endpoint during live probe |
| 67 | Smithsonian OAI (`si_smithsonian_oai`) | `https://repository.si.edu` | HTTP 403 Forbidden on OAI-PMH endpoint during live probe |
| 68 | Univ. Kansas (`ku_scholarworks_oai`) | `https://kuscholarworks.ku.edu` | HTTP 403 Forbidden on OAI-PMH endpoint during live probe |
| 69 | Indiana Univ. (`iu_scholarworks_oai`) | `https://scholarworks.iu.edu` | HTTP 403 Forbidden on OAI-PMH endpoint during live probe |
| 70 | Rice Univ. Scholarship (`rice_scholarship_oai`) | `https://scholarship.rice.edu` | HTTP 403 Forbidden on OAI-PMH endpoint during live probe |
| 71 | UMass Amherst (`umass_scholarworks_oai`) | `https://scholarworks.umass.edu` | HTTP 403 Forbidden on OAI-PMH endpoint during live probe |

### Rejected Duplicate Registration IDs (Endpoint Preserved Active — 1 Record)

| Rejected ID | Classification | Active Canonical Source Preserved | Reason |
|---|---|---|---|
| `hadith_cdn_mirror` | **Rejected duplicate registration ID** (NOT an excluded/unavailable URL) | `hadith_api` (#157 — `cdn.jsdelivr.net/gh/fawazahmed0/hadith-api@1/editions.json`) | Prevented registering a duplicate provider pointing to the already-active `hadith_api` endpoint; `hadith_api` remains active and the expansion slot was assigned to bilingual `hadith_muslim_json`. |
