# AYNOX-Library

AYNOX Library is a native Android application (Kotlin + Jetpack Compose + Material 3) for structured, category-based multilingual book discovery across **414 unique verified online sources** organized into **12 Library Categories**, resilient offline EPUB/PDF/HTML/TXT reading with Arabic RTL support and interactive page curl, custom bookshelves, full UI personalization, and offline-first storage.

> **Runtime Note:** This repository is a native Android (Kotlin + Jetpack Compose) project (`com.aistudio.aynoxlibrary.m7k2px`). Build and test verification run via `gradle` (`:app:testDebugUnitTest`, `:app:assembleDebug`).

## Implemented Features

- **414 Verified Online Sources Organized Across 12 Library Categories**
  - **12 Library Categories (`LibraryCategory`)**:
    1. Mathematics & Statistics (`math_stats`)
    2. CS & Programming (`cs_programming`)
    3. Science & Engineering (`science_engineering`)
    4. Academic Research & Theses (`academic_research`)
    5. Open Textbooks & Education (`open_textbooks`)
    6. Arabic Libraries (`arabic_libraries`)
    7. French Libraries (`french_libraries`)
    8. English Libraries (`english_libraries`)
    9. History & Humanities (`history_humanities`)
    10. Literature & Public Domain (`literature_public_domain`)
    11. Islamic Studies & Heritage (`islamic_heritage`)
    12. General & Multidisciplinary (`general_multidisciplinary`)
  - **Modular Source Adapters (`data/provider/`)**: Combines core libraries (`Gutendex`, `Open Library`, `Internet Archive`, `OpenAlex`, `Google Books`, `Apple Books`, `OPDS`), **complete Bibm@th integration (`bibmath_net` across all 19 live sections, 3,513 indexed items)** + **13 verified mathematics sources** (`OEIS`, `CultureMath ENS`, `NIST DLMF`, `Paul's Online Math Notes`, `Open Logic Project`, `J.S. Milne CourseNotes`, `Sheldon Axler`, `Boyd Stanford`, `Jiří Lebl`, `Oscar Levin Discrete Math`, `Stitz-Zeager`, `Columbia Stacks Project`, `Evan Chen Napkin`) + restored **`Numdam` (`numdam_oai`, direct PDFs)**, **71 GitHub catalogs** (`Exo7`, `Stanford CS221/229/230`, `Think Python/Stats/OS/Bayes2/DSP/Complexity2`, `ModSimPy`, `SICP`, `Fastbook`, `D2L.ai`, `Mathematics for Machine Learning`, `HoTT Book`, `Pro Git`, `The Rust Book`, `Crafting Interpreters`, `Open Data Structures`, `Book of Proof`, `Category Theory for Programmers`, `Eloquent JavaScript`, `Jeff Erickson Algorithms`, `Competitive Programmer's Handbook`, `Probabilistic ML`, `Statistical Rethinking`, `OSSU CS/Math/Bioinfo`, `OpenITI`, `Awesome` subject lists), **9 HAL & ISIDORE endpoints**, **3 public OPDS catalogs** (`Unglue.it`, `Kiwix`, `Ebooks Libres & Gratuits`), **47 Wikimedia multilingual catalogs** (`Wikisource`, `Wikibooks`, `Wikiversity`, `Wikiquote`, `Wikimedia Commons`, `Wikipedia`), **170 OAI-PMH 2.0 archives**, and **93 REST/GraphQL/Elastic/DSpace7/SRU/OSF/Feed catalogs**.
  - Full audit of all **414 active sources** (`288` fully functional + `123` search-only metadata + `1` restricted + `2` temporarily unavailable in active catalog), **71 excluded sources**, and **1 rejected duplicate registration ID** (`hadith_cdn_mirror`, active under `hadith_api`) is documented in [`SOURCE_STATUS.md`](SOURCE_STATUS.md).
  - **Accelerated Category-First & Cover-Reliable Search Architecture**:
    - `0` network calls on cold startup or when browsing the 12-Category Explore Hub; category cards and headers display locally available book counts from Room (`cached_books` + `downloaded_books`) alongside source counts.
    - Smart router selects **5–8 relevant enabled sources** per search across all 414 sources weighted by active category, regional/domain hints (Algeria/Maghreb, Psychology, Math, French Prepa/Bibm@th, CS/AI, Islamic Hadith vs Quran/Tafsir, Humanities), access type, functionality status, query language (`ar`/`fr`/`en`), and format (`PDF`/`EPUB`); opt-in **Search All Libraries** streams all matching enabled sources via `Semaphore(5)`, channel-coalesced batch emissions (`tryReceive`), and `4.5s` timeouts.
    - End-to-end cover reliability via `CoverUrlHelper` (`http://` → `https://` upgrade, loopback preservation, Open Library `?default=false`, placeholder/1x1 pixel rejection), dedicated fast `imageOkHttpClient`, 48MB Coil disk cache, and clean title fallback cards.
    - Categorized **Manage Sources** dialog with 12 collapsible categories, category-level switches, and one-tap presets (`Mathematics`, `Programming`, `Arabic`, `French`, `English`, `Academic`).
- **5-Destination Persistent Navigation (`NavigationBar` / `NavigationRail`)**
  - **Home**: Personalized greeting, live Online/Offline banner, **Reading Now** multi-book resume cards (`Page X / Y` or `Ch X / Y` + `%` + non-destructive Remove from Reading Now), metadata-driven Recommendations, Recently Added, Custom Shelves overview, and Categories.
  - **Explore (Discover)**: Category Hub with Featured Libraries Strip & 12 Library Category cards, in-category detail header with `"Explore Top Books"`, access-type filters (`Public Domain`, `Open Access`, `Free`), included-source chips, `All` / `Free` / `Premium` modes, progressive streaming, and card-level **Continue Reading**, **Read Now**, and **Download & Read** actions.
  - **My Library**: Dedicated **`Reading Now`** tab alongside `All`, `Favorites`, `Downloaded`, `Imported`, `History`, `Queue`, and **`Collections`**; custom bookshelves with colors, presets/custom covers, and drag-and-drop reordering; Android SAF import/export and duplicate file/URL checks.
  - **Downloads**: Transfer queue with progress, Cancel, Retry, HTTP `Range` (`206 Partial Content`) Pause/Resume, and normalized `sourceUrl` + SHA-256 duplicate download prevention.
  - **Profile / Settings**: `System`/`Light`/`Dark` mode, accent themes, gallery/preset app wallpapers, custom Arabic & Latin fonts (`Cairo`, `Amiri`, `Playfair`, etc.), reactive **Arabic (`العربية` + RTL)**, **English**, and **French (`Français`)** localization, Manage Sources, Offline Translation packs (`ML Kit`, strictly user-initiated), Storage & Cache management, and JSON Annotation Export via SAF.
- **Professional Offline Reader**
  - **EPUB 2/3, PDF (`PdfRenderer`), HTML, and TXT** with finger-driven **interactive page curl** + natural fold shadows, RTL Arabic & LTR English/French tap/drag zones, bounded 2-bitmap PDF rendering cache, exact anchor restoration across rotation/font resize, bookmarks, 5-color highlights + notes, in-book search, and user-approved offline translation overlay (`ML Kit`).
- **Resilient Book Downloads & Multilingual Localization**
  - Direct file resolution for `Open Library` / `Internet Archive` (`/metadata/{id}/files` filename & path-segment resolution instead of brittle `{id}.pdf` guesses) and URL-encoded `GitHubCatalogProvider` paths.
  - Strict content inspection rejecting HTML/XHTML/JSON masquerades on PDF/EPUB URLs, BOM-tolerant `%PDF-` signature validation, HTTP redirect/`Accept` header support, `.part` cleanup, and `"Open Official Source"` fallback links on download failures.
  - Corrected `"Online"` (`"عبر الإنترنت"` in Arabic, `"En ligne"` in French) localization across all discovery, navigation, printing, and monetization controls.
- **Native Android Printing & Printable PDF Export (`BookPrintManager`)**
  - **PDF Books (`PdfStreamingPrintAdapter`)**: Direct Android `PrintManager` streaming via `PrintDocumentAdapter` with low-memory per-page `PdfRenderer` monochrome support and `PageRange` filtering.
  - **EPUB / HTML / TXT Books**: Multi-page printable PDF generation (`StaticLayout` + bundled TTF fonts `Cairo`, `Amiri`, `Noto Naskh Arabic`, `Playfair Display`, `Plus Jakarta Sans` + Android `PdfDocument` with `PDFBox` vector fallback), honoring RTL Arabic direction, user font size, line height, margins, justification, running chapter headers, page footers, and job cancellation.
  - Accessible directly from both `ReaderScreen` and `LibraryScreen` with Android SAF `"Save / Export Printable PDF"` fallback (`CreateDocument("application/pdf")`) when system print services are unavailable.
  - **DRM & Copyright Enforcement**: Books flagged `isDrmProtected` strictly block printing and printable PDF export (`PrintLaunchResult.DrmBlocked` / `SecurityException`).
- **Database & APK Optimization**
  - Room `AppDatabase` **v9** with non-destructive `MIGRATION_1_2` through `MIGRATION_8_9`, targeted query indices, and bounded cache pruning (`search_cache <= 60`, `cached_books <= 250`).

## Architecture

- `core/i18n/`: `AppLanguage`, `AynoxStrings` (`EnglishStrings`, `ArabicStrings`, `FrenchStrings`), `LocalAynoxStrings`
- `core/model/`: `BookItem`, `LibraryCategory` (12 categories), `SourceAccessType`, `SourceFunctionalityStatus`, `SearchQuery`, `FormatFilter`, `AvailabilityFilter`, `YearFilter`, `BookCategories`, `ProviderStatus`, `ProviderDescriptor`
- `core/network/`: `NetworkModule`, `CoverUrlHelper`, `RetryBackoffInterceptor`, `NetworkErrorMapper`, `NetworkConnectivityObserver`
- `data/provider/`: `BookProvider`, `VerifiedSourceRegistry` (414 sources + category-aware router), `BibMathProvider` (`bibmath_catalog.json.gz`), `MathCatalogProvider`, `VerifiedSourcesMathCatalog`, `VerifiedSourcesOaiCatalog`, `VerifiedSourcesExpansionCatalog`, `VerifiedSources300Catalog`, `VerifiedSources400Catalog`, `ExpansionCatalogProviders`, `ExpansionJsonParsers`, `ExpansionXmlParsers`, `ArchiveMetadataResolver`, `ExpandedSourceCatalog`, `AcademicAndDigitalRestProviders`, plus `GitHubCatalogProvider`, `HalArchiveProvider`, `OaiPmhProvider`, `OpdsPublicProvider`, `MediaWikiBookProvider`, `RestCatalogProviders`, `GutendexProvider`, `OpenLibraryProvider`, `InternetArchiveProvider`, `OpenAlexBooksProvider`, `GoogleBooksProvider`, `AppleBooksProvider`, `OpdsPremiumProvider`
- `data/local/`: Room `AppDatabase` (v9 + `MIGRATION_1_2`..`MIGRATION_8_9`), `LibraryDao`, entities, and DataStore `PreferencesStore`
- `data/repository/`: `BookSearchRepository`, `DownloadRepository`, `ReaderRepository`, `LibraryCollectionsRepository`, `FirestoreSyncRepository`, `ReadingStatsRepository`
- `reader/`: `EpubParser`, `PdfReaderEngine`, `PlainTextParser`, `PageCurlPhysics`, `BookPaginationHelper`, `BookPrintManager`, `MlKitTranslationManager`
- `ui/`: Material 3 screens (`HomeScreen`, `DiscoverScreen`, `LibraryScreen`, `DownloadsScreen`, `SettingsScreen`, `BookDetailScreen`, `ReaderScreen`, `FilterScreen`, `StatisticsScreen`), `CategoryExploreComponents`, `ManageSourcesDialog`, & ViewModels

## Build & Test Instructions

```bash
# Run all unit & Robolectric tests (with Firebase Auth & Firestore emulators for sync rule tests)
firebase emulators:exec --only auth,firestore "gradle :app:testDebugUnitTest"

# Run offline/unit & Robolectric tests
gradle :app:testDebugUnitTest --tests "com.example.*"

# Build Debug APK
gradle :app:assembleDebug
```

## APK Location

- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`
- Release APK: `app/build/outputs/apk/release/app-release.apk` (when upload keystore env vars are configured)
