# AYNOX-Library — 100 Verified Online Sources & Category Architecture Audit

This document audits all **100 unique, genuinely verified online library sources** integrated across **12 Library Categories**, alongside the **13 Search-Only metadata sources**, **1 Restricted connector**, and **11 Unavailable / Excluded catalogs**.

> **Anti-Freeze & Category-First Lazy Loading Policy**
> - **Startup network calls**: `0` (app opens immediately even offline; `HomeViewModel`, `DiscoverViewModel`, and the 12-Category Explore Hub load strictly local metadata).
> - **Smart Category-Aware Query Router**: Queries **5–8 high-signal enabled sources** weighted by active `LibraryCategory` (`+80` primary / `+45` cross-listed), `SourceAccessType`, `SourceFunctionalityStatus`, query language (`ar`/`fr`/`en`), domain keywords, and format filter (`PDF`/`EPUB`).
> - **Search All Libraries**: Explicit user toggle in **Discover** and **Filters** expands to all enabled sources in the active scope using `Semaphore(5)` max concurrency, `4.5s` per-provider timeouts, and progressive streaming waves.

---

## 1. Category Taxonomy & Primary Breakdown (12 Categories = 100 Sources)

| # | Category ID | English Title | Primary Sources |
|---|---|---|---:|
| 1 | `math_stats` | Mathematics & Statistics | 9 |
| 2 | `cs_programming` | CS & Programming | 12 |
| 3 | `science_engineering` | Science & Engineering | 15 |
| 4 | `academic_research` | Academic Research & Theses | 14 |
| 5 | `open_textbooks` | Open Textbooks & Education | 9 |
| 6 | `arabic_libraries` | Arabic Libraries | 3 (17 total incl. cross-listed) |
| 7 | `french_libraries` | French Libraries | 5 (27 total incl. cross-listed) |
| 8 | `english_libraries` | English Libraries | 4 (45+ total incl. cross-listed) |
| 9 | `history_humanities` | History & Humanities | 9 |
| 10 | `literature_public_domain` | Literature & Public Domain | 6 |
| 11 | `islamic_heritage` | Islamic Studies & Heritage | 5 |
| 12 | `general_multidisciplinary` | General & Multidisciplinary | 9 |

---

## 2. Functionality Classification Summary

| Classification | Count | Definition |
|---|---:|---|
| **Fully Functional** (`FULLY_FUNCTIONAL`) | **86** | Live query search returning direct readable/downloadable formats (`PDF`, `EPUB`, `HTML`, `TXT`) or open reader links. |
| **Search-Only / Metadata** (`SEARCH_ONLY`) | **13** | Genuine search returning verified bibliographic metadata and official web preview URLs (`google_books`, `apple_books`, `isidore_huma_num`, `pubmed_bookshelf`, `crossref_books`, `poetrydb`, `chronicling_america`, `dblp`, `openaire_graph`, `datacite_commons`, `figshare_open`, `sefaria_texts`, `hathitrust_bib`). |
| **Restricted** (`RESTRICTED`) | **1** | User-authenticated private catalog connector (`opds_premium` OPDS 1.2/2.0). |
| **Unavailable / Excluded** (`UNAVAILABLE`) | **11** | Excluded from registry due to anti-bot 403/Cloudflare, proprietary walls, closed DRM, or duplicate catalog consolidation. |

---

## 3. Complete Inventory of 100 Verified Active Sources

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

### B. Exo7 Mathematics, Open Textbooks, CS & Classical Corpus GitHub Catalogs (20)
| # | ID | Name | Primary Category | Adapter | Languages | Formats | Access | Status |
|---|---|---|---|---|---|---|---|---|
| 8 | `exo7_cours` | Exo7 • Cours de Mathématiques | Mathematics & Statistics | `GitHubCatalogProvider` | fr | PDF | Open Access | Functional |
| 9 | `exo7_exercices` | Exo7 • Exercices Corrigés | Mathematics & Statistics | `GitHubCatalogProvider` | fr | PDF | Open Access | Functional |
| 10 | `exo7_deepmath` | Exo7 • Deepmath (AI & Maths) | Mathematics & Statistics | `GitHubCatalogProvider` | fr | PDF | Open Access | Functional |
| 11 | `exo7_python1` | Exo7 • Python au Lycée 1 | CS & Programming | `GitHubCatalogProvider` | fr | PDF | Open Access | Functional |
| 12 | `exo7_python2` | Exo7 • Python au Lycée 2 | CS & Programming | `GitHubCatalogProvider` | fr | PDF | Open Access | Functional |
| 13 | `exo7_python1_en` | Exo7 • Python High School (EN) | CS & Programming | `GitHubCatalogProvider` | en | PDF | Open Access | Functional |
| 14 | `exo7_algorithmes` | Exo7 • Algorithmes | CS & Programming | `GitHubCatalogProvider` | fr | PDF | Open Access | Functional |
| 15 | `exo7_quantum` | Exo7 • Informatique Quantique | CS & Programming | `GitHubCatalogProvider` | fr | PDF | Open Access | Functional |
| 16 | `exo7_logique` | Exo7 • Logique Mathématique | Mathematics & Statistics | `GitHubCatalogProvider` | fr | PDF | Open Access | Functional |
| 17 | `free_prog_books_en` | Free Programming Books (EN) | CS & Programming | `GitHubCatalogProvider` | en | PDF, EPUB, HTML | Open Access | Functional |
| 18 | `free_prog_books_ar` | Free Programming Books (AR) | CS & Programming | `GitHubCatalogProvider` | ar | PDF, EPUB, HTML | Open Access | Functional |
| 19 | `free_prog_books_fr` | Free Programming Books (FR) | CS & Programming | `GitHubCatalogProvider` | fr | PDF, EPUB, HTML | Open Access | Functional |
| 20 | `awesome_math` | Awesome Mathematics | Mathematics & Statistics | `GitHubCatalogProvider` | en, fr | PDF, EPUB, HTML | Open Access | Functional |
| 21 | `awesome_math_books` | Awesome Open Math Books | Mathematics & Statistics | `GitHubCatalogProvider` | en | PDF, EPUB, HTML | Open Access | Functional |
| 22 | `ossu_cs` | OSSU Computer Science | CS & Programming | `GitHubCatalogProvider` | en | PDF, EPUB, HTML | Open Access | Functional |
| 23 | `ossu_data_science` | OSSU Data Science & Stats | Mathematics & Statistics | `GitHubCatalogProvider` | en | PDF, EPUB, HTML | Open Access | Functional |
| 24 | `awesome_cs_books` | Awesome Technical Books | CS & Programming | `GitHubCatalogProvider` | en | PDF, EPUB, HTML | Open Access | Functional |
| 25 | `mit_ocw` | MIT OpenCourseWare GitHub | Open Textbooks & Education | `GitHubCatalogProvider` | en | EPUB, PDF, HTML | Open Access | Functional |
| 26 | `standard_ebooks_gh` | Standard Ebooks Public GitHub | Literature & Public Domain | `GitHubCatalogProvider` | en | EPUB, PDF, HTML | Public Domain | Functional |
| 27 | `openiti_corpus` | OpenITI Classical Arabic Heritage | Islamic Studies & Heritage | `GitHubCatalogProvider` | ar, en | EPUB, PDF, HTML | Public Domain | Functional |

### C. HAL Open Archives & ISIDORE Research Portal (9)
| # | ID | Name | Primary Category | Adapter | Languages | Formats | Access | Status |
|---|---|---|---|---|---|---|---|---|
| 28 | `hal_books` | HAL • Open Books & Chapters | Academic Research & Theses | `HalArchiveProvider` | fr, en | PDF | Open Access | Functional |
| 29 | `hal_lecture_notes` | HAL • Lecture Notes (Cours) | Open Textbooks & Education | `HalArchiveProvider` | fr, en | PDF | Open Access | Functional |
| 30 | `hal_theses` | HAL TEL • Doctoral Theses | Academic Research & Theses | `HalArchiveProvider` | fr, en | PDF | Open Access | Functional |
| 31 | `hal_inria` | HAL INRIA • CS & Applied Math | CS & Programming | `HalArchiveProvider` | fr, en | PDF | Open Access | Functional |
| 32 | `hal_cnrs` | HAL CNRS • Research Archive | Science & Engineering | `HalArchiveProvider` | fr, en | PDF | Open Access | Functional |
| 33 | `hal_math` | HAL Mathématiques | Mathematics & Statistics | `HalArchiveProvider` | fr, en | PDF | Open Access | Functional |
| 34 | `hal_shs` | HAL SHS • Humanities & Law | History & Humanities | `HalArchiveProvider` | fr, en | PDF | Open Access | Functional |
| 35 | `hal_physics` | HAL Physique • Physics & Energy | Science & Engineering | `HalArchiveProvider` | fr, en | PDF | Open Access | Functional |
| 36 | `isidore_huma_num` | ISIDORE Humanities & Social Sciences | History & Humanities | `IsidoreProvider` | fr, en, es, de | HTML | Open Access | Search-Only |

### D. Public OPDS 1.2 Feeds (2)
| # | ID | Name | Primary Category | Adapter | Languages | Formats | Access | Status |
|---|---|---|---|---|---|---|---|---|
| 37 | `unglueit_opds` | Unglue.it Open Ebooks | Literature & Public Domain | `OpdsPublicProvider` | en, fr, es | EPUB, PDF | Open Access | Functional |
| 38 | `kiwix_opds` | Kiwix Offline Library Catalog | Open Textbooks & Education | `OpdsPublicProvider` | en, ar, fr, es, de | HTML, PDF | Open Access | Functional |

### E. Wikimedia Multilingual Public Domain Texts & Commons PDFs (14)
| # | IDs | Names | Primary Category | Adapter | Languages | Formats | Access | Status |
|---|---|---|---|---|---|---|---|---|
| 39–43 | `wikisource_{en,ar,fr,de,es}` | Wikisource (EN / AR / FR / DE / ES) | English / Arabic / French / Literature | `MediaWikiBookProvider` | en, ar, fr, de, es | HTML | Public Domain | Functional |
| 44–48 | `wikibooks_{en,ar,fr,de,es}` | Wikibooks (EN / AR / FR / DE / ES) | English / Arabic / French / Open Textbooks | `MediaWikiBookProvider` | en, ar, fr, de, es | HTML | Open Access | Functional |
| 49–51 | `wikiversity_{en,ar,fr}` | Wikiversity (EN / AR / FR) | English / Arabic / French | `MediaWikiBookProvider` | en, ar, fr | HTML | Open Access | Functional |
| 52 | `wikimedia_commons_pdf` | Wikimedia Commons PDFs | General & Multidisciplinary | `MediaWikiBookProvider` | en, fr, ar, de, es | PDF | Public Domain | Functional |

### F. Academic OAI-PMH 2.0 Repositories (15)
| # | ID | Name | Endpoint | Primary Category | Languages | Formats | Access | Status |
|---|---|---|---|---|---|---|---|---|
| 53 | `oapen_oai` | OAPEN Open Access Books | `library.oapen.org/oai/request` | Academic Research & Theses | en, fr, de | PDF, EPUB, HTML | Open Access | Functional |
| 54 | `doab_oai` | DOAB Directory of Open Books | `directory.doabooks.org/oai/request` | Academic Research & Theses | en, fr, de, es | PDF, EPUB, HTML | Open Access | Functional |
| 55 | `persee_oai` | Persée Scientific Library | `oai.persee.fr/oai` | French Libraries | fr, en | PDF, EPUB, HTML | Open Access | Functional |
| 56 | `erudit_oai` | Érudit Francophone Archive | `oai.erudit.org/oai/request` | French Libraries | fr, en | PDF, EPUB, HTML | Open Access | Functional |
| 57 | `openedition_oai` | OpenEdition Books Archive | `oai.openedition.org/` | History & Humanities | fr, en, es | PDF, EPUB, HTML | Open Access | Functional |
| 58 | `philarchive_oai` | PhilArchive Philosophy | `philarchive.org/oai.pl` | History & Humanities | en, fr | PDF, EPUB, HTML | Open Access | Functional |
| 59 | `un_digitallib_oai` | UN Digital Library | `digitallibrary.un.org/oai2d` | General & Multidisciplinary | en, fr, ar, es | PDF, EPUB, HTML | Open Access | Functional |
| 60 | `numdam_oai` | Numdam • Digital Mathematics | `www.numdam.org/oai` | Mathematics & Statistics | fr, en | PDF, EPUB, HTML | Open Access | Functional |
| 61 | `cern_cds_oai` | CERN Document Server | `cds.cern.ch/oai2d` | Science & Engineering | en, fr | PDF, EPUB, HTML | Open Access | Functional |
| 62 | `mit_dspace_oai` | MIT DSpace Theses & Books | `dspace.mit.edu/oai/request` | Academic Research & Theses | en | PDF, EPUB, HTML | Open Access | Functional |
| 63 | `harvard_dash_oai` | Harvard DASH Repository | `dash.harvard.edu/oai/request` | Academic Research & Theses | en | PDF, EPUB, HTML | Open Access | Functional |
| 64 | `escholarship_oai` | UC eScholarship Repository | `escholarship.org/oai` | Academic Research & Theses | en | PDF, EPUB, HTML | Open Access | Functional |
| 65 | `cambridge_apollo_oai` | Cambridge Apollo Repository | `repository.cam.ac.uk/oai/request` | Academic Research & Theses | en | PDF, EPUB, HTML | Open Access | Functional |
| 66 | `oxford_ora_oai` | Oxford Research Archive (ORA) | `ora.ox.ac.uk/oai` | Academic Research & Theses | en | PDF, EPUB, HTML | Open Access | Functional |
| 67 | `scielo_oai` | SciELO Open Scientific Archive | `scielo.br/oai/scielo-oai.php` | Science & Engineering | en, es | PDF, EPUB, HTML | Open Access | Functional |

### G. Open Textbooks, STEM, Historical, Multilingual & Heritage REST APIs (33)
| # | ID | Name | Adapter | Primary Category | Languages | Formats | Access | Status |
|---|---|---|---|---|---|---|---|---|
| 68 | `openstax` | OpenStax Textbooks | `RestCatalogProvider` | Open Textbooks & Education | en, es | PDF, HTML | Open Access | Functional |
| 69 | `open_textbook_library` | Open Textbook Library | `RestCatalogProvider` | Open Textbooks & Education | en | PDF, EPUB, HTML | Open Access | Functional |
| 70 | `arxiv` | arXiv e-Prints & Notes | `RestCatalogProvider` | Science & Engineering | en | PDF | Open Access | Functional |
| 71 | `zenodo_books` | Zenodo Open Publications | `RestCatalogProvider` | General & Multidisciplinary | en, fr, de, es | PDF, EPUB | Open Access | Functional |
| 72 | `inspire_hep` | CERN INSPIRE-HEP | `RestCatalogProvider` | Science & Engineering | en | PDF | Open Access | Functional |
| 73 | `nasa_ntrs` | NASA Technical Reports | `RestCatalogProvider` | Science & Engineering | en | PDF | Public Domain | Functional |
| 74 | `eric_ed` | ERIC Education Library | `RestCatalogProvider` | Open Textbooks & Education | en | PDF | Public Domain | Functional |
| 75 | `osti_gov` | OSTI.GOV Open Science | `RestCatalogProvider` | Science & Engineering | en | PDF | Public Domain | Functional |
| 76 | `worldbank_docs` | World Bank Open Knowledge | `RestCatalogProvider` | History & Humanities | en, fr, ar, es | PDF, TXT | Open Access | Functional |
| 77 | `europepmc` | Europe PMC Open Access | `RestCatalogProvider` | Science & Engineering | en | PDF | Open Access | Functional |
| 78 | `pubmed_bookshelf` | NCBI PubMed Bookshelf | `RestCatalogProvider` | Science & Engineering | en | HTML | Free | Search-Only |
| 79 | `plos` | PLOS Open Science | `RestCatalogProvider` | Science & Engineering | en | PDF | Open Access | Functional |
| 80 | `biorxiv` | bioRxiv Preprints | `RestCatalogProvider` | Science & Engineering | en | PDF | Open Access | Functional |
| 81 | `medrxiv` | medRxiv Preprints | `RestCatalogProvider` | Science & Engineering | en | PDF | Open Access | Functional |
| 82 | `crossref_books` | Crossref Open Books Index | `RestCatalogProvider` | Academic Research & Theses | en, fr, de, es | HTML | Free | Search-Only |
| 83 | `poetrydb` | PoetryDB Anthology | `RestCatalogProvider` | English Libraries | en | TXT, HTML | Public Domain | Search-Only |
| 84 | `alquran_cloud` | AlQuran Cloud (القرآن) | `RestCatalogProvider` | Islamic Studies & Heritage | ar, en, fr | TXT, HTML | Free | Functional |
| 85 | `hadith_api` | Open Hadith Library | `RestCatalogProvider` | Islamic Studies & Heritage | ar, en, fr | TXT, HTML | Open Access | Functional |
| 86 | `loc_books` | Library of Congress Books | `AcademicRestProvider` | History & Humanities | en, fr, es | PDF, HTML | Public Domain | Functional |
| 87 | `chronicling_america` | Chronicling America (LOC) | `AcademicRestProvider` | History & Humanities | en | HTML | Public Domain | Search-Only |
| 88 | `theses_fr` | Theses.fr • Thèses Françaises | `AcademicRestProvider` | Academic Research & Theses | fr, en | PDF, HTML | Open Access | Functional |
| 89 | `dblp` | DBLP Computer Science | `AcademicRestProvider` | CS & Programming | en | HTML | Open Access | Search-Only |
| 90 | `semantic_scholar` | Semantic Scholar Open Graph | `AcademicRestProvider` | Academic Research & Theses | en | PDF, HTML | Open Access | Functional |
| 91 | `openaire_graph` | OpenAIRE Research Graph | `AcademicRestProvider` | General & Multidisciplinary | en, fr, de, es | HTML | Open Access | Search-Only |
| 92 | `datacite_commons` | DataCite Open Commons | `AcademicRestProvider` | Academic Research & Theses | en, fr, de | HTML | Open Access | Search-Only |
| 93 | `osf_preprints` | OSF Preprints Archive | `AcademicRestProvider` | Science & Engineering | en | PDF | Open Access | Functional |
| 94 | `figshare_open` | Figshare Open Science | `AcademicRestProvider` | Science & Engineering | en | HTML, PDF | Open Access | Search-Only |
| 95 | `librivox_books` | LibriVox Public Classics | `AcademicRestProvider` | Literature & Public Domain | en, fr, de, es | EPUB, HTML | Public Domain | Functional |
| 96 | `sefaria_texts` | Sefaria Classical Humanities | `AcademicRestProvider` | History & Humanities | en | HTML | Public Domain | Search-Only |
| 97 | `bccampus_open` | BCcampus Open Textbooks | `AcademicRestProvider` | Open Textbooks & Education | en, fr | HTML, PDF | Open Access | Functional |
| 98 | `islamhouse_api` | IslamHouse Multilingual Library | `AcademicRestProvider` | Islamic Studies & Heritage | ar, en, fr, es | PDF, HTML | Free | Functional |
| 99 | `tanzil_quran` | Tanzil Verified Quran Corpus | `AcademicRestProvider` | Islamic Studies & Heritage | ar, en | TXT, HTML | Public Domain | Functional |
| 100 | `hathitrust_bib` | HathiTrust Bibliographic API | `AcademicRestProvider` | History & Humanities | en, fr, ar | HTML | Public Domain | Search-Only |

---

## 4. Dropped / Excluded Sources (Honest Verification Audit — 11)

| Source | Endpoint / Domain | Reason Excluded |
|---|---|---|
| Gallica (BnF) | `gallica.bnf.fr` | HTTP 403 anti-bot challenge on automated mobile API requests |
| data.bnf.fr | `data.bnf.fr` | HTTP 403 Forbidden from server |
| AIM Open Textbook Initiative | `aimath.org` | Static HTML catalog only; no JSON, OPDS, or OAI API |
| Standard Ebooks OPDS | `standardebooks.org/feeds/opds` | HTTP 401 Patron-only Basic Auth; integrated public `standardebooks` GitHub API instead |
| Noor Book / Kotobati | `noor-book.com` | Cloudflare HTML challenge; no official public API |
| LibreTexts | `libretexts.org` | No unified public search JSON/OPDS endpoint returning open book downloads |
| DOAJ | `doaj.org/api/search/articles` | Article-level index rather than full digital books/monographs |
| Europeana / DPLA | `api.europeana.eu` / `api.dp.la` | Restricted: require developer API keys prior to querying |
| Feedbooks / ManyBooks | `manybooks.net` | Proprietary web catalog / authentication walls |
| Kindle / Storytel / Abjjad / Everand | Commercial storefronts | DRM-restricted closed ecosystems without public APIs |
| Internet Archive Readium OPDS | `archive.org/services/opds/catalog` | Consolidated into `internet_archive` to maintain zero duplicate catalog entries |
