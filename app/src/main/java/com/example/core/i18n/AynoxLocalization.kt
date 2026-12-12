package com.example.core.i18n

import androidx.compose.runtime.staticCompositionLocalOf
import com.example.core.model.BookAvailabilityState
import com.example.core.model.BookCategory
import com.example.core.model.LibraryCategory
import com.example.core.model.SourceAccessType
import com.example.core.model.SourceFunctionalityStatus
import com.example.data.local.AccentTheme
import com.example.data.local.PageTurnStyle
import com.example.data.local.ReaderFontChoice
import com.example.data.local.ReaderThemeMode
import com.example.data.local.ReadingDirectionMode
import com.example.data.local.TranslationDisplayMode
import com.example.data.repository.SyncStatusBadge

enum class AppLanguage(val code: String, val nativeLabel: String, val isRtl: Boolean) {
  ENGLISH("en", "English", false),
  ARABIC("ar", "العربية", true),
  FRENCH("fr", "Français", false),
}

data class AynoxFormatStrings(
  val removeDownloadLabel: String,
  val removeDownloadDialogTitle: String,
  val removeDownloadDialogMessage: String,
  val deleteEntireBookLabel: String,
  val manageDownloadedFormatsLabel: String,
  val downloadedFormatsTitle: String,
  val formatStatusDownloaded: String,
  val formatStatusAvailableOnline: String,
  val formatStatusDownloading: String,
  val formatStatusPaused: String,
  val formatStatusFailed: String,
  val formatStatusQueued: String,
  val formatStatusMissingFile: String,
  val formatStatusOpenInReader: String,
  val openFormatLabel: String,
  val reDownloadFormatLabel: String,
  val formatRemovedMsgFormat: String,
  val formatBlockedInReaderMsgFormat: String,
  val noDownloadedFormatsHint: String,
  val activeQueuedCountFormat: String,
  val otherFormatsAndDataPreservedNote: String,
)

private val EnglishFormatStrings =
  AynoxFormatStrings(
    removeDownloadLabel = "Remove Download",
    removeDownloadDialogTitle = "Remove %s download?",
    removeDownloadDialogMessage = "Remove the local %1\$s file (%2\$s) for \"%3\$s\"? Other downloaded formats, online catalog metadata, bookmarks, highlights, and reading progress stay safe, and you can re-download %1\$s anytime.",
    deleteEntireBookLabel = "Delete Book Entirely",
    manageDownloadedFormatsLabel = "Manage Downloaded Formats",
    downloadedFormatsTitle = "Downloaded Formats",
    formatStatusDownloaded = "Downloaded",
    formatStatusAvailableOnline = "Available Online",
    formatStatusDownloading = "Downloading…",
    formatStatusPaused = "Paused",
    formatStatusFailed = "Failed",
    formatStatusQueued = "Queued",
    formatStatusMissingFile = "Missing File",
    formatStatusOpenInReader = "Open in Reader",
    openFormatLabel = "Open %s",
    reDownloadFormatLabel = "Re-download %s",
    formatRemovedMsgFormat = "Removed %s download.",
    formatBlockedInReaderMsgFormat = "Close %s in the reader before removing its download.",
    noDownloadedFormatsHint = "No local format files downloaded for this book yet.",
    activeQueuedCountFormat = "%d transfers • %d files",
    otherFormatsAndDataPreservedNote = "Removing a format only deletes its local file; bookmarks, highlights, collections, and other formats stay intact.",
  )

private val ArabicFormatStrings =
  AynoxFormatStrings(
    removeDownloadLabel = "إزالة التنزيل",
    removeDownloadDialogTitle = "إزالة تنزيل %s؟",
    removeDownloadDialogMessage = "هل تريد إزالة ملف %1\$s المحلي (%2\$s) لكتاب «%3\$s»؟ ستبقى الصيغ الأخرى المحمّلة وبيانات الفهرس والعلامات المرجعية والتظليلات وتقدم القراءة محفوظة، ويمكنك إعادة تنزيل %1\$s في أي وقت.",
    deleteEntireBookLabel = "حذف الكتاب بالكامل",
    manageDownloadedFormatsLabel = "إدارة الصيغ المحمّلة",
    downloadedFormatsTitle = "الصيغ المحمّلة",
    formatStatusDownloaded = "تم التنزيل",
    formatStatusAvailableOnline = "متاح للتنزيل",
    formatStatusDownloading = "جارٍ التنزيل…",
    formatStatusPaused = "متوقف مؤقتاً",
    formatStatusFailed = "فشل",
    formatStatusQueued = "في الانتظار",
    formatStatusMissingFile = "الملف مفقود",
    formatStatusOpenInReader = "مفتوح في القارئ",
    openFormatLabel = "فتح %s",
    reDownloadFormatLabel = "إعادة تنزيل %s",
    formatRemovedMsgFormat = "تمت إزالة تنزيل %s.",
    formatBlockedInReaderMsgFormat = "أغلق صيغة %s في القارئ قبل إزالة تنزيلها.",
    noDownloadedFormatsHint = "لا توجد ملفات صيغ محمّلة لهذا الكتاب حالياً.",
    activeQueuedCountFormat = "%d عمليات نقل • %d ملفات",
    otherFormatsAndDataPreservedNote = "ملاحظة: إزالة الصيغة تحذف ملفها المحلي فقط؛ وتبقى العلامات والتظليلات والمجموعات والصيغ الأخرى سليمة.",
  )

private val FrenchFormatStrings =
  AynoxFormatStrings(
    removeDownloadLabel = "Supprimer le téléchargement",
    removeDownloadDialogTitle = "Supprimer le téléchargement %s ?",
    removeDownloadDialogMessage = "Supprimer le fichier local %1\$s (%2\$s) pour « %3\$s » ? Les autres formats téléchargés, la fiche du catalogue, vos signets, surlignages et votre progression restent intacts, et vous pourrez retélécharger %1\$s à tout moment.",
    deleteEntireBookLabel = "Supprimer le livre entier",
    manageDownloadedFormatsLabel = "Gérer les formats téléchargés",
    downloadedFormatsTitle = "Formats téléchargés",
    formatStatusDownloaded = "Téléchargé",
    formatStatusAvailableOnline = "Disponible en ligne",
    formatStatusDownloading = "Téléchargement…",
    formatStatusPaused = "En pause",
    formatStatusFailed = "Échec",
    formatStatusQueued = "En attente",
    formatStatusMissingFile = "Fichier manquant",
    formatStatusOpenInReader = "Ouvert dans le lecteur",
    openFormatLabel = "Ouvrir %s",
    reDownloadFormatLabel = "Retélécharger %s",
    formatRemovedMsgFormat = "Téléchargement %s supprimé.",
    formatBlockedInReaderMsgFormat = "Fermez le format %s dans le lecteur avant de le supprimer.",
    noDownloadedFormatsHint = "Aucun format téléchargé localement pour ce livre.",
    activeQueuedCountFormat = "%d transferts • %d fichiers",
    otherFormatsAndDataPreservedNote = "Supprimer un format efface uniquement son fichier local ; signets, surlignages, collections et autres formats restent intacts.",
  )

data class AynoxPersonalizationStrings(
  val becauseYouReadFormat: String,
  val popularInInterestsTitle: String,
  val popularInInterestsTopicFormat: String,
  val discoverSomethingNewTitle: String,
  val exploreOtherCategoriesTitle: String,
  val notInterestedLabel: String,
  val reasonMatchesTopicFormat: String,
  val reasonByFavoriteAuthorFormat: String,
  val reasonRecentSearch: String,
  val reasonLanguagePick: String,
  val reasonDiscoveryGem: String,
  val matchBadgeFormat: String,
)

private val EnglishPersonalizationStrings =
  AynoxPersonalizationStrings(
    becauseYouReadFormat = "Because you read \"%s\"",
    popularInInterestsTitle = "Popular in Your Interests",
    popularInInterestsTopicFormat = "Popular in %s",
    discoverSomethingNewTitle = "Discover Something New",
    exploreOtherCategoriesTitle = "Explore Other Categories",
    notInterestedLabel = "Not interested",
    reasonMatchesTopicFormat = "Matches %s",
    reasonByFavoriteAuthorFormat = "By %s",
    reasonRecentSearch = "Related to your recent search",
    reasonLanguagePick = "Top read in your language",
    reasonDiscoveryGem = "Fresh gem • %s",
    matchBadgeFormat = "%d%% Match",
  )

private val ArabicPersonalizationStrings =
  AynoxPersonalizationStrings(
    becauseYouReadFormat = "لأنك قرأت «%s»",
    popularInInterestsTitle = "شائع في اهتماماتك",
    popularInInterestsTopicFormat = "شائع في %s",
    discoverSomethingNewTitle = "اكتشف شيئاً جديداً",
    exploreOtherCategoriesTitle = "استكشف تصنيفات أخرى",
    notInterestedLabel = "غير مهتم",
    reasonMatchesTopicFormat = "يطابق اهتمامك بـ %s",
    reasonByFavoriteAuthorFormat = "من مؤلفات %s",
    reasonRecentSearch = "مرتبط ببحثك الأخير",
    reasonLanguagePick = "مختار بلغتك المفضلة",
    reasonDiscoveryGem = "اكتشاف مميز • %s",
    matchBadgeFormat = "توافق %d%%",
  )

private val FrenchPersonalizationStrings =
  AynoxPersonalizationStrings(
    becauseYouReadFormat = "Parce que vous avez lu « %s »",
    popularInInterestsTitle = "Populaire dans vos intérêts",
    popularInInterestsTopicFormat = "Populaire en %s",
    discoverSomethingNewTitle = "Découvrir de nouveaux horizons",
    exploreOtherCategoriesTitle = "Explorer d'autres catégories",
    notInterestedLabel = "Pas intéressé",
    reasonMatchesTopicFormat = "Correspond à %s",
    reasonByFavoriteAuthorFormat = "Par %s",
    reasonRecentSearch = "Lié à votre recherche récente",
    reasonLanguagePick = "Sélection dans votre langue",
    reasonDiscoveryGem = "Pépite à découvrir • %s",
    matchBadgeFormat = "%d%% pertinent",
  )

data class AynoxExtraStrings(
  val sourceFormat: String,
  val alsoIndexedOnFormat: String,
  val tabOverview: String,
  val tabSummary: String,
  val tabAbout: String,
  val readMatchScoreLabel: String,
  val downloadPausedFormat: String,
  val availableOfflineFormats: String,
  val drmNoticeText: String,
  val moreByAuthorFormat: String,
  val inToReadQueue: String,
  val addToQueue: String,
  val viewComparison: String,
  val noSynopsisFormat: String,
  val subjectsLabel: String,
  val metaProvider: String,
  val metaAvailability: String,
  val metaLanguage: String,
  val metaPublisher: String,
  val metaPublished: String,
  val metaPages: String,
  val metaLicense: String,
  val metaFileSize: String,
  val metaPrice: String,
  val metaAlsoOn: String,
  val createCollectionHint: String,
  val localReaderProfile: String,
  val editLabel: String,
  val pendingOpsFormat: String,
  val lastSyncedFormat: String,
  val googleSyncBenefit: String,
  val autoCloudSync: String,
  val offlineSyncQueueHint: String,
  val translationPackSummaryFormat: String,
  val cachedTranslationsFormat: String,
  val defaultTranslationDisplay: String,
  val clearShortCache: String,
  val defaultFontLabel: String,
  val defaultBackgroundLabel: String,
  val defaultPageTurnLabel: String,
  val defaultReadingDirectionLabel: String,
  val storageBreakdownFormat: String,
  val appVersionLine: String,
  val developerBrandLine: String,
  val licensesLabel: String,
  val profileNameLabel: String,
  val displayNameLabel: String,
  val confirmClearSearchHistoryMsg: String,
  val confirmResetPersonalizationMsg: String,
  val openSourceAttributionsTitle: String,
  val coverImageContentDescFormat: String,
  val drmProtectedDesc: String,
  val removeFromQueueDesc: String,
  val addToQueueDesc: String,
  val removeFromCompareDesc: String,
  val compareEditionDesc: String,
  val queuedStatusLabel: String,
  val infoBtnLabel: String,
  val authRequiredShort: String,
  val didYouMeanFormat: String,
  val showingResultsForFormat: String,
  val searchInsteadForFormat: String,
  val noExactMatchesTitle: String,
  val noExactMatchesHint: String,
  val exactMatchesHeaderFormat: String,
  val broaderRelatedHeaderFormat: String,
  // Profile Photo
  val changePhotoLabel: String,
  val removePhotoLabel: String,
  val cropPhotoTitle: String,
  val zoomLabel: String,
  val cropDragHint: String,
  val photoUpdatedMsg: String,
  val photoRemovedMsg: String,
  // Local-Only AI & Model Manager
  val localAiTitle: String,
  val localModelsTab: String,
  val localAiPrivacyHint: String,
  val availableStorageFormat: String,
  val deviceRamFormat: String,
  val activeModelLabel: String,
  val noModelInstalledHint: String,
  val installUseModel: String,
  val activeChipLabel: String,
  val insufficientRamWarning: String,
  val insufficientStorageWarning: String,
  val verifyingChecksumLabel: String,
  val mathHelpPromptLabel: String,
  val codeHelpPromptLabel: String,
  val studyQuestionsPromptLabel: String,
  val explainTextPromptLabel: String,
  val localChatModeLabel: String,
  val bookAdvisorModeLabel: String,
  val stopGeneratingLabel: String,
  val clearChatLabel: String,
  val localThinkingLabel: String,
  val localGeneratingFormat: String,
  // Homepage 15 Discovery Categories
  val catContinueReading: String,
  val catRecentlyAdded: String,
  val catFreeBooks: String,
  val catMathematics: String,
  val catPsychology: String,
  val catCsProgramming: String,
  val catEngineeringTech: String,
  val catPhysics: String,
  val catLiteratureNovels: String,
  val catHistory: String,
  val catPhilosophy: String,
  val catLanguages: String,
  val catIslamicStudies: String,
  val catPopularAcademic: String,
  val catRecommendedBooks: String,
  val discoverCuratedBooksCta: String,
  val seeAllInDiscover: String,
  // Auto-discovery & Reader zoom
  val loadingShelvesHint: String,
  val loadingMoreBooks: String,
  val updatingLibraryBackground: String,
  val offlineEmptyShelfHint: String,
  val zoomInLabel: String,
  val zoomOutLabel: String,
  val resetZoomFitLabel: String,
  val resetTextSizeLabel: String,
  val textSizeLabel: String,
  // Theme Gallery (21 Themes)
  val themeGalleryTitle: String,
  val themeGallerySubtitle: String,
  val openThemeGalleryCta: String,
  val instantLivePreview: String,
  val previewingThemeFormat: String,
  val applyThemeLabel: String,
  val cancelPreviewLabel: String,
  val activeThemeBadge: String,
  val customAccentTitle: String,
  val customAccentHexHint: String,
  val invalidHexWarning: String,
  val applyHexLabel: String,
  val resetCustomAccent: String,
  val signatureDarkTag: String,
  val signatureLightTag: String,
  val themeAppliedMsgFormat: String,
  val appThemeDefaultsRestoredMsg: String,
  // Islamic Studies Subcategories
  val islamicAllSubcategory: String,
  val islamicSubQuranTafsir: String,
  val islamicSubHadithSunnah: String,
  val islamicSubFiqh: String,
  val islamicSubHistory: String,
  val islamicSubAqeedah: String,
  val islamicSubClassicalHeritage: String,
  val islamicSubAcademic: String,
  // Redesigned About Page
  val aboutTitle: String,
  val openAboutPage: String,
  val aboutTagline: String,
  val aboutDescription: String,
  val aboutVersionBuildFormat: String,
  val aboutFeaturesTitle: String,
  val aboutFeatureSourcesTitleFormat: String,
  val aboutFeatureSourcesDescFormat: String,
  val aboutFeatureReaderTitle: String,
  val aboutFeatureReaderDesc: String,
  val aboutFeatureLocalAiTitle: String,
  val aboutFeatureLocalAiDesc: String,
  val aboutFeatureTranslationTitle: String,
  val aboutFeatureTranslationDesc: String,
  val aboutFeatureShelvesTitle: String,
  val aboutFeatureShelvesDesc: String,
  val aboutLanguagesTitle: String,
  val aboutPrivacyTitle: String,
  val aboutPrivacyBody: String,
  val aboutStorageTitle: String,
  val aboutLicensesBtnLabel: String,
  val aboutDeveloperTitle: String,
  val aboutDeveloperRole: String,
  // Reader Image Zoom Customization
  val pdfZoomCustomizeTitle: String,
  val pdfFitModeLabel: String,
  val pdfFitPageLabel: String,
  val pdfFitWidthLabel: String,
  val pdfMaxZoomFormat: String,
  val pdfDoubleTapZoomFormat: String,
  val pdfRotationFormat: String,
  val pdfRotateClockwiseLabel: String,
  val pdfResetZoomImagePrefsLabel: String,
  val pdfZoomCustomizeBtnDesc: String,
  val pdfPanUpDesc: String,
  val pdfPanDownDesc: String,
  val pdfPanLeftDesc: String,
  val pdfPanRightDesc: String,
  val availableBooksCountFormat: String,
  // Islamic Content Filtering & Restricted Books
  val islamicFilterSectionTitle: String,
  val islamicFilterPrivacySubtitle: String,
  val islamicFilterModeLabel: String,
  val islamicFilterModeShowAll: String,
  val islamicFilterModeMarkRestricted: String,
  val islamicFilterModeHideRestricted: String,
  val islamicFilterCategoriesTitle: String,
  val restrictedCatAtheismAdvocacy: String,
  val restrictedCatAntiReligiousPropaganda: String,
  val restrictedCatRejectionOfBeliefs: String,
  val customRestrictedTopicsTitle: String,
  val customRestrictedTopicsHint: String,
  val addTopicLabel: String,
  val restrictedBadgeLabel: String,
  val hiddenBooksBannerFormat: String,
  val reviewFilteredBooksLabel: String,
  val reviewFilteredBooksTitle: String,
  val reviewFilteredBooksEmpty: String,
  val allowThisBookLabel: String,
  val bookOverriddenAllowedLabel: String,
  val removeOverrideLabel: String,
  val clearOverridesLabel: String,
  val restoreFilterDefaultsLabel: String,
  val filterDefaultsRestoredMsg: String,
  val classificationReasonFormat: String,
  val matchedCustomTopicFormat: String,
  val safeDeleteBookTitle: String,
  val safeDeleteBookMessageFormat: String,
  val deleteOfflineBookLabel: String,
  val classificationNeutralAcademicNote: String,
  val classificationReligiousRefutationNote: String,
  // Popularity Metrics & Search Sorting
  val sortingTitle: String,
  val sortedByFormat: String,
  val sortMostRelevant: String,
  val sortMostLiked: String,
  val sortMostViewed: String,
  val sortMostDownloaded: String,
  val sortHighestRated: String,
  val sortMostCited: String,
  val sortNewestFirst: String,
  val sortMostPopular: String,
  val sortTitleAsc: String,
  val sortAuthorAsc: String,
  val sortOldestFirst: String,
  val popularityStatsLabel: String,
  val popularityMetricsUnavailable: String,
  val likesLabel: String,
  val viewsLabel: String,
  val downloadsStatLabel: String,
  val ratingLabel: String,
  val citationsReadsLabel: String,
  val starsLabel: String,
  val readingLogAddsLabel: String,
  val wantToReadAddsLabel: String,
  val editionsLabel: String,
)

data class AynoxStrings(
  val appName: String,
  val tabHome: String,
  val tabExplore: String,
  val tabLibrary: String,
  val tabDownloads: String,
  val tabSettings: String,
  val greetingMorning: String,
  val greetingAfternoon: String,
  val greetingEvening: String,
  val continueReading: String,
  val recommendedForYou: String,
  val popularBooks: String,
  val freeLibrary: String,
  val premiumLibrary: String,
  val recentlyAdded: String,
  val categories: String,
  val viewAll: String,
  val searchHint: String,
  val searchPremiumHint: String,
  val exploreAll: String,
  val exploreFree: String,
  val explorePremium: String,
  val offlineBanner: String,
  val retry: String,
  val cancel: String,
  val save: String,
  val delete: String,
  val close: String,
  val create: String,
  val rename: String,
  val download: String,
  val readOffline: String,
  val openOffline: String,
  val bookDetails: String,
  val myLibraryTitle: String,
  val favorites: String,
  val downloaded: String,
  val imported: String,
  val history: String,
  val collections: String,
  val newCollection: String,
  val importBook: String,
  val downloadsTitle: String,
  val noDownloadsTitle: String,
  val noDownloadsHint: String,
  val pause: String,
  val resume: String,
  val settingsTitle: String,
  val appearanceSection: String,
  val themeSystem: String,
  val themeLight: String,
  val themeDark: String,
  val accentColor: String,
  val languageSection: String,
  val readingPrefsSection: String,
  val storageSection: String,
  val clearCache: String,
  val privacySection: String,
  val clearSearchHistory: String,
  val exportAnnotations: String,
  val aboutSection: String,
  val online: String,
  val offline: String,
  val emptyLibraryTitle: String,
  val emptyLibraryHint: String,
  val addToCollection: String,
  val shareBook: String,
  val officialStore: String,
  val webPreview: String,
  val noInternetCachedError: String,
  val filtersTitle: String,
  val resetAll: String,
  val applyFilters: String,
  val aiAssistantTitle: String,
  val askAiHint: String,
  val dashboardTitle: String,
  val readingQueue: String,
  val compareEditions: String,
  val similarBooks: String,
  val duplicateManager: String,
  val resetPersonalization: String,
  val cacheExpiration: String,
  val summarizeChapter: String,
  val pagedView: String,
  val scrollingView: String,
  val tabAi: String,
  val askYourBook: String,
  val studyStudio: String,
  val aiDiscovery: String,
  val summaries: String,
  val quizzes: String,
  val flashcards: String,
  val offlineLanguagesTitle: String,
  val offlineTranslationSubtitle: String,
  val cloudSyncTitle: String,
  val signInGoogle: String,
  val signOut: String,
  val syncNow: String,
  val ctxTranslate: String,
  val ctxExplain: String,
  val ctxDefine: String,
  val ctxCopy: String,
  val ctxHighlight: String,
  val ctxAskAi: String,
  // Stage 2: Custom Bookshelves
  val myShelves: String,
  val editShelf: String,
  val shelfColor: String,
  val shelfCover: String,
  val chooseFromGallery: String,
  val quickTemplates: String,
  val booksCountSuffix: String,
  val dragToReorderHint: String,
  val allBooksSection: String,
  // Stage 3: Personalization & Smart Home Dashboard
  val personalizationTitle: String,
  val appWallpaper: String,
  val appFontLabel: String,
  val readerFontLabel: String,
  val fontSizeLabel: String,
  val lineSpacingLabel: String,
  val marginsLabel: String,
  val readerBgLabel: String,
  val readerTextColorLabel: String,
  val livePreviewLabel: String,
  val saveChangesLabel: String,
  val restoreDefaultsLabel: String,
  val currentlyReadingLabel: String,
  val quickStatsLabel: String,
  val booksCompletedLabel: String,
  val hoursReadLabel: String,
  val pagesReadLabel: String,
  val streakDaysLabel: String,
  val customizeBtnLabel: String,
  // Stage 4: Reading Now, Action Buttons & Source Manager
  val readingNow: String,
  val readNow: String,
  val downloadAndRead: String,
  val removeFromReadingNow: String,
  val manageSources: String,
  val positionPageFormat: String,
  val positionChapterFormat: String,
  val searchAllLibraries: String,
  val cancelSearch: String,
  val discoverReadyTitle: String,
  val discoverReadyHint: String,
  val enableAllSources: String,
  val disableAllSources: String,
  // Stage 5: 100 Sources & 12 Library Categories
  val browseLibraryCategories: String,
  val sourcesCountFormat: String,
  val featuredSourcesLabel: String,
  val allSourcesInCategory: String,
  val browseFeaturedCategoryBooks: String,
  val searchWithinCategoryHint: String,
  val backToCategories: String,
  val accessPublicDomain: String,
  val accessOpenAccess: String,
  val accessFree: String,
  val accessRestricted: String,
  val statusFunctional: String,
  val statusSearchOnly: String,
  val statusRestricted: String,
  val statusUnavailable: String,
  val presetsLabel: String,
  val presetMath: String,
  val presetProgramming: String,
  val presetArabic: String,
  val presetFrench: String,
  val presetEnglish: String,
  val presetAcademic: String,
  // Stage 6: Status Localization, Downloads, Native Printing & Affiliate System
  val onlineOnly: String,
  val availableOnline: String,
  val availableOffline: String,
  val offlineReady: String,
  val downloadableLabel: String,
  val providerRestrictedLabel: String,
  val freeLabel: String,
  val premiumLabel: String,
  val cachedStatusTag: String,
  val openOfficialSource: String,
  val printBook: String,
  val savePrintablePdf: String,
  val printingPreparing: String,
  val printServiceUnavailable: String,
  val printDrmBlocked: String,
  val extra: AynoxExtraStrings,
) {
  val sourceFormat: String get() = extra.sourceFormat
  val alsoIndexedOnFormat: String get() = extra.alsoIndexedOnFormat
  val tabOverview: String get() = extra.tabOverview
  val tabSummary: String get() = extra.tabSummary
  val tabAbout: String get() = extra.tabAbout
  val readMatchScoreLabel: String get() = extra.readMatchScoreLabel
  val downloadPausedFormat: String get() = extra.downloadPausedFormat
  val availableOfflineFormats: String get() = extra.availableOfflineFormats
  val drmNoticeText: String get() = extra.drmNoticeText
  val moreByAuthorFormat: String get() = extra.moreByAuthorFormat
  val inToReadQueue: String get() = extra.inToReadQueue
  val addToQueue: String get() = extra.addToQueue
  val viewComparison: String get() = extra.viewComparison
  val noSynopsisFormat: String get() = extra.noSynopsisFormat
  val subjectsLabel: String get() = extra.subjectsLabel
  val metaProvider: String get() = extra.metaProvider
  val metaAvailability: String get() = extra.metaAvailability
  val metaLanguage: String get() = extra.metaLanguage
  val metaPublisher: String get() = extra.metaPublisher
  val metaPublished: String get() = extra.metaPublished
  val metaPages: String get() = extra.metaPages
  val metaLicense: String get() = extra.metaLicense
  val metaFileSize: String get() = extra.metaFileSize
  val metaPrice: String get() = extra.metaPrice
  val metaAlsoOn: String get() = extra.metaAlsoOn
  val createCollectionHint: String get() = extra.createCollectionHint
  val localReaderProfile: String get() = extra.localReaderProfile
  val editLabel: String get() = extra.editLabel
  val pendingOpsFormat: String get() = extra.pendingOpsFormat
  val lastSyncedFormat: String get() = extra.lastSyncedFormat
  val googleSyncBenefit: String get() = extra.googleSyncBenefit
  val autoCloudSync: String get() = extra.autoCloudSync
  val offlineSyncQueueHint: String get() = extra.offlineSyncQueueHint
  val translationPackSummaryFormat: String get() = extra.translationPackSummaryFormat
  val cachedTranslationsFormat: String get() = extra.cachedTranslationsFormat
  val defaultTranslationDisplay: String get() = extra.defaultTranslationDisplay
  val clearShortCache: String get() = extra.clearShortCache
  val defaultFontLabel: String get() = extra.defaultFontLabel
  val defaultBackgroundLabel: String get() = extra.defaultBackgroundLabel
  val defaultPageTurnLabel: String get() = extra.defaultPageTurnLabel
  val defaultReadingDirectionLabel: String get() = extra.defaultReadingDirectionLabel
  val storageBreakdownFormat: String get() = extra.storageBreakdownFormat
  val appVersionLine: String get() = extra.appVersionLine
  val developerBrandLine: String get() = extra.developerBrandLine
  val licensesLabel: String get() = extra.licensesLabel
  val profileNameLabel: String get() = extra.profileNameLabel
  val displayNameLabel: String get() = extra.displayNameLabel
  val confirmClearSearchHistoryMsg: String get() = extra.confirmClearSearchHistoryMsg
  val confirmResetPersonalizationMsg: String get() = extra.confirmResetPersonalizationMsg
  val openSourceAttributionsTitle: String get() = extra.openSourceAttributionsTitle
  val coverImageContentDescFormat: String get() = extra.coverImageContentDescFormat
  val drmProtectedDesc: String get() = extra.drmProtectedDesc
  val removeFromQueueDesc: String get() = extra.removeFromQueueDesc
  val addToQueueDesc: String get() = extra.addToQueueDesc
  val removeFromCompareDesc: String get() = extra.removeFromCompareDesc
  val compareEditionDesc: String get() = extra.compareEditionDesc
  val queuedStatusLabel: String get() = extra.queuedStatusLabel
  val infoBtnLabel: String get() = extra.infoBtnLabel
  val authRequiredShort: String get() = extra.authRequiredShort
  val didYouMeanFormat: String get() = extra.didYouMeanFormat
  val showingResultsForFormat: String get() = extra.showingResultsForFormat
  val searchInsteadForFormat: String get() = extra.searchInsteadForFormat
  val noExactMatchesTitle: String get() = extra.noExactMatchesTitle
  val noExactMatchesHint: String get() = extra.noExactMatchesHint
  val exactMatchesHeaderFormat: String get() = extra.exactMatchesHeaderFormat
  val broaderRelatedHeaderFormat: String get() = extra.broaderRelatedHeaderFormat
  val changePhotoLabel: String get() = extra.changePhotoLabel
  val removePhotoLabel: String get() = extra.removePhotoLabel
  val cropPhotoTitle: String get() = extra.cropPhotoTitle
  val zoomLabel: String get() = extra.zoomLabel
  val cropDragHint: String get() = extra.cropDragHint
  val photoUpdatedMsg: String get() = extra.photoUpdatedMsg
  val photoRemovedMsg: String get() = extra.photoRemovedMsg
  val localAiTitle: String get() = extra.localAiTitle
  val localModelsTab: String get() = extra.localModelsTab
  val localAiPrivacyHint: String get() = extra.localAiPrivacyHint
  val availableStorageFormat: String get() = extra.availableStorageFormat
  val deviceRamFormat: String get() = extra.deviceRamFormat
  val activeModelLabel: String get() = extra.activeModelLabel
  val noModelInstalledHint: String get() = extra.noModelInstalledHint
  val installUseModel: String get() = extra.installUseModel
  val activeChipLabel: String get() = extra.activeChipLabel
  val insufficientRamWarning: String get() = extra.insufficientRamWarning
  val insufficientStorageWarning: String get() = extra.insufficientStorageWarning
  val verifyingChecksumLabel: String get() = extra.verifyingChecksumLabel
  val mathHelpPromptLabel: String get() = extra.mathHelpPromptLabel
  val codeHelpPromptLabel: String get() = extra.codeHelpPromptLabel
  val studyQuestionsPromptLabel: String get() = extra.studyQuestionsPromptLabel
  val explainTextPromptLabel: String get() = extra.explainTextPromptLabel
  val localChatModeLabel: String get() = extra.localChatModeLabel
  val bookAdvisorModeLabel: String get() = extra.bookAdvisorModeLabel
  val stopGeneratingLabel: String get() = extra.stopGeneratingLabel
  val clearChatLabel: String get() = extra.clearChatLabel
  val localThinkingLabel: String get() = extra.localThinkingLabel
  val localGeneratingFormat: String get() = extra.localGeneratingFormat
  val catContinueReading: String get() = extra.catContinueReading
  val catRecentlyAdded: String get() = extra.catRecentlyAdded
  val catFreeBooks: String get() = extra.catFreeBooks
  val catMathematics: String get() = extra.catMathematics
  val catPsychology: String get() = extra.catPsychology
  val catCsProgramming: String get() = extra.catCsProgramming
  val catEngineeringTech: String get() = extra.catEngineeringTech
  val catPhysics: String get() = extra.catPhysics
  val catLiteratureNovels: String get() = extra.catLiteratureNovels
  val catHistory: String get() = extra.catHistory
  val catPhilosophy: String get() = extra.catPhilosophy
  val catLanguages: String get() = extra.catLanguages
  val catIslamicStudies: String get() = extra.catIslamicStudies
  val catPopularAcademic: String get() = extra.catPopularAcademic
  val catRecommendedBooks: String get() = extra.catRecommendedBooks
  val discoverCuratedBooksCta: String get() = extra.discoverCuratedBooksCta
  val seeAllInDiscover: String get() = extra.seeAllInDiscover
  val loadingShelvesHint: String get() = extra.loadingShelvesHint
  val loadingMoreBooks: String get() = extra.loadingMoreBooks
  val updatingLibraryBackground: String get() = extra.updatingLibraryBackground
  val offlineEmptyShelfHint: String get() = extra.offlineEmptyShelfHint
  val zoomInLabel: String get() = extra.zoomInLabel
  val zoomOutLabel: String get() = extra.zoomOutLabel
  val resetZoomFitLabel: String get() = extra.resetZoomFitLabel
  val resetTextSizeLabel: String get() = extra.resetTextSizeLabel
  val textSizeLabel: String get() = extra.textSizeLabel
  val themeGalleryTitle: String get() = extra.themeGalleryTitle
  val themeGallerySubtitle: String get() = extra.themeGallerySubtitle
  val openThemeGalleryCta: String get() = extra.openThemeGalleryCta
  val instantLivePreview: String get() = extra.instantLivePreview
  val previewingThemeFormat: String get() = extra.previewingThemeFormat
  val applyThemeLabel: String get() = extra.applyThemeLabel
  val cancelPreviewLabel: String get() = extra.cancelPreviewLabel
  val activeThemeBadge: String get() = extra.activeThemeBadge
  val customAccentTitle: String get() = extra.customAccentTitle
  val customAccentHexHint: String get() = extra.customAccentHexHint
  val invalidHexWarning: String get() = extra.invalidHexWarning
  val applyHexLabel: String get() = extra.applyHexLabel
  val resetCustomAccent: String get() = extra.resetCustomAccent
  val signatureDarkTag: String get() = extra.signatureDarkTag
  val signatureLightTag: String get() = extra.signatureLightTag
  val themeAppliedMsgFormat: String get() = extra.themeAppliedMsgFormat
  val appThemeDefaultsRestoredMsg: String get() = extra.appThemeDefaultsRestoredMsg
  val islamicAllSubcategory: String get() = extra.islamicAllSubcategory
  val islamicSubQuranTafsir: String get() = extra.islamicSubQuranTafsir
  val islamicSubHadithSunnah: String get() = extra.islamicSubHadithSunnah
  val islamicSubFiqh: String get() = extra.islamicSubFiqh
  val islamicSubHistory: String get() = extra.islamicSubHistory
  val islamicSubAqeedah: String get() = extra.islamicSubAqeedah
  val islamicSubClassicalHeritage: String get() = extra.islamicSubClassicalHeritage
  val islamicSubAcademic: String get() = extra.islamicSubAcademic
  val aboutTitle: String get() = extra.aboutTitle
  val openAboutPage: String get() = extra.openAboutPage
  val aboutTagline: String get() = extra.aboutTagline
  val aboutDescription: String get() = extra.aboutDescription
  val aboutVersionBuildFormat: String get() = extra.aboutVersionBuildFormat
  val aboutFeaturesTitle: String get() = extra.aboutFeaturesTitle
  val aboutFeatureSourcesTitleFormat: String get() = extra.aboutFeatureSourcesTitleFormat
  val aboutFeatureSourcesDescFormat: String get() = extra.aboutFeatureSourcesDescFormat
  val aboutFeatureReaderTitle: String get() = extra.aboutFeatureReaderTitle
  val aboutFeatureReaderDesc: String get() = extra.aboutFeatureReaderDesc
  val aboutFeatureLocalAiTitle: String get() = extra.aboutFeatureLocalAiTitle
  val aboutFeatureLocalAiDesc: String get() = extra.aboutFeatureLocalAiDesc
  val aboutFeatureTranslationTitle: String get() = extra.aboutFeatureTranslationTitle
  val aboutFeatureTranslationDesc: String get() = extra.aboutFeatureTranslationDesc
  val aboutFeatureShelvesTitle: String get() = extra.aboutFeatureShelvesTitle
  val aboutFeatureShelvesDesc: String get() = extra.aboutFeatureShelvesDesc
  val aboutLanguagesTitle: String get() = extra.aboutLanguagesTitle
  val aboutPrivacyTitle: String get() = extra.aboutPrivacyTitle
  val aboutPrivacyBody: String get() = extra.aboutPrivacyBody
  val aboutStorageTitle: String get() = extra.aboutStorageTitle
  val aboutLicensesBtnLabel: String get() = extra.aboutLicensesBtnLabel
  val aboutDeveloperTitle: String get() = extra.aboutDeveloperTitle
  val aboutDeveloperRole: String get() = extra.aboutDeveloperRole
  val pdfZoomCustomizeTitle: String get() = extra.pdfZoomCustomizeTitle
  val pdfFitModeLabel: String get() = extra.pdfFitModeLabel
  val pdfFitPageLabel: String get() = extra.pdfFitPageLabel
  val pdfFitWidthLabel: String get() = extra.pdfFitWidthLabel
  val pdfMaxZoomFormat: String get() = extra.pdfMaxZoomFormat
  val pdfDoubleTapZoomFormat: String get() = extra.pdfDoubleTapZoomFormat
  val pdfRotationFormat: String get() = extra.pdfRotationFormat
  val pdfRotateClockwiseLabel: String get() = extra.pdfRotateClockwiseLabel
  val pdfResetZoomImagePrefsLabel: String get() = extra.pdfResetZoomImagePrefsLabel
  val pdfZoomCustomizeBtnDesc: String get() = extra.pdfZoomCustomizeBtnDesc
  val pdfPanUpDesc: String get() = extra.pdfPanUpDesc
  val pdfPanDownDesc: String get() = extra.pdfPanDownDesc
  val pdfPanLeftDesc: String get() = extra.pdfPanLeftDesc
  val pdfPanRightDesc: String get() = extra.pdfPanRightDesc
  val islamicFilterSectionTitle: String get() = extra.islamicFilterSectionTitle
  val islamicFilterPrivacySubtitle: String get() = extra.islamicFilterPrivacySubtitle
  val islamicFilterModeLabel: String get() = extra.islamicFilterModeLabel
  val islamicFilterModeShowAll: String get() = extra.islamicFilterModeShowAll
  val islamicFilterModeMarkRestricted: String get() = extra.islamicFilterModeMarkRestricted
  val islamicFilterModeHideRestricted: String get() = extra.islamicFilterModeHideRestricted
  val islamicFilterCategoriesTitle: String get() = extra.islamicFilterCategoriesTitle
  val restrictedCatAtheismAdvocacy: String get() = extra.restrictedCatAtheismAdvocacy
  val restrictedCatAntiReligiousPropaganda: String get() = extra.restrictedCatAntiReligiousPropaganda
  val restrictedCatRejectionOfBeliefs: String get() = extra.restrictedCatRejectionOfBeliefs
  val customRestrictedTopicsTitle: String get() = extra.customRestrictedTopicsTitle
  val customRestrictedTopicsHint: String get() = extra.customRestrictedTopicsHint
  val addTopicLabel: String get() = extra.addTopicLabel
  val restrictedBadgeLabel: String get() = extra.restrictedBadgeLabel
  val hiddenBooksBannerFormat: String get() = extra.hiddenBooksBannerFormat
  val reviewFilteredBooksLabel: String get() = extra.reviewFilteredBooksLabel
  val reviewFilteredBooksTitle: String get() = extra.reviewFilteredBooksTitle
  val reviewFilteredBooksEmpty: String get() = extra.reviewFilteredBooksEmpty
  val allowThisBookLabel: String get() = extra.allowThisBookLabel
  val bookOverriddenAllowedLabel: String get() = extra.bookOverriddenAllowedLabel
  val removeOverrideLabel: String get() = extra.removeOverrideLabel
  val clearOverridesLabel: String get() = extra.clearOverridesLabel
  val restoreFilterDefaultsLabel: String get() = extra.restoreFilterDefaultsLabel
  val filterDefaultsRestoredMsg: String get() = extra.filterDefaultsRestoredMsg
  val classificationReasonFormat: String get() = extra.classificationReasonFormat
  val matchedCustomTopicFormat: String get() = extra.matchedCustomTopicFormat
  val safeDeleteBookTitle: String get() = extra.safeDeleteBookTitle
  val safeDeleteBookMessageFormat: String get() = extra.safeDeleteBookMessageFormat
  val deleteOfflineBookLabel: String get() = extra.deleteOfflineBookLabel
  val classificationNeutralAcademicNote: String get() = extra.classificationNeutralAcademicNote
  val classificationReligiousRefutationNote: String get() = extra.classificationReligiousRefutationNote
  val sortingTitle: String get() = extra.sortingTitle
  val sortedByFormat: String get() = extra.sortedByFormat
  val sortMostRelevant: String get() = extra.sortMostRelevant
  val sortMostLiked: String get() = extra.sortMostLiked
  val sortMostViewed: String get() = extra.sortMostViewed
  val sortMostDownloaded: String get() = extra.sortMostDownloaded
  val sortHighestRated: String get() = extra.sortHighestRated
  val sortMostCited: String get() = extra.sortMostCited
  val sortNewestFirst: String get() = extra.sortNewestFirst
  val sortMostPopular: String get() = extra.sortMostPopular
  val sortTitleAsc: String get() = extra.sortTitleAsc
  val sortAuthorAsc: String get() = extra.sortAuthorAsc
  val sortOldestFirst: String get() = extra.sortOldestFirst
  val popularityStatsLabel: String get() = extra.popularityStatsLabel
  val popularityMetricsUnavailable: String get() = extra.popularityMetricsUnavailable
  val likesLabel: String get() = extra.likesLabel
  val viewsLabel: String get() = extra.viewsLabel
  val downloadsStatLabel: String get() = extra.downloadsStatLabel
  val ratingLabel: String get() = extra.ratingLabel
  val citationsReadsLabel: String get() = extra.citationsReadsLabel
  val starsLabel: String get() = extra.starsLabel
  val readingLogAddsLabel: String get() = extra.readingLogAddsLabel
  val wantToReadAddsLabel: String get() = extra.wantToReadAddsLabel
  val editionsLabel: String get() = extra.editionsLabel

  private val personalizationStrings: AynoxPersonalizationStrings
    get() =
      when (inferredLanguage()) {
        AppLanguage.ARABIC -> ArabicPersonalizationStrings
        AppLanguage.FRENCH -> FrenchPersonalizationStrings
        AppLanguage.ENGLISH -> EnglishPersonalizationStrings
      }

  val becauseYouReadFormat: String get() = personalizationStrings.becauseYouReadFormat
  val popularInInterestsTitle: String get() = personalizationStrings.popularInInterestsTitle
  val popularInInterestsTopicFormat: String get() = personalizationStrings.popularInInterestsTopicFormat
  val discoverSomethingNewTitle: String get() = personalizationStrings.discoverSomethingNewTitle
  val exploreOtherCategoriesTitle: String get() = personalizationStrings.exploreOtherCategoriesTitle
  val notInterestedLabel: String get() = personalizationStrings.notInterestedLabel
  val reasonMatchesTopicFormat: String get() = personalizationStrings.reasonMatchesTopicFormat
  val reasonByFavoriteAuthorFormat: String get() = personalizationStrings.reasonByFavoriteAuthorFormat
  val reasonRecentSearch: String get() = personalizationStrings.reasonRecentSearch
  val reasonLanguagePick: String get() = personalizationStrings.reasonLanguagePick
  val reasonDiscoveryGem: String get() = personalizationStrings.reasonDiscoveryGem
  val matchBadgeFormat: String get() = personalizationStrings.matchBadgeFormat

  private val formatStrings: AynoxFormatStrings
    get() =
      when (inferredLanguage()) {
        AppLanguage.ARABIC -> ArabicFormatStrings
        AppLanguage.FRENCH -> FrenchFormatStrings
        AppLanguage.ENGLISH -> EnglishFormatStrings
      }

  val removeDownloadLabel: String get() = formatStrings.removeDownloadLabel
  val removeDownloadDialogTitle: String get() = formatStrings.removeDownloadDialogTitle
  val removeDownloadDialogMessage: String get() = formatStrings.removeDownloadDialogMessage
  val deleteEntireBookLabel: String get() = formatStrings.deleteEntireBookLabel
  val manageDownloadedFormatsLabel: String get() = formatStrings.manageDownloadedFormatsLabel
  val downloadedFormatsTitle: String get() = formatStrings.downloadedFormatsTitle
  val formatStatusDownloaded: String get() = formatStrings.formatStatusDownloaded
  val formatStatusAvailableOnline: String get() = formatStrings.formatStatusAvailableOnline
  val formatStatusDownloading: String get() = formatStrings.formatStatusDownloading
  val formatStatusPaused: String get() = formatStrings.formatStatusPaused
  val formatStatusFailed: String get() = formatStrings.formatStatusFailed
  val formatStatusQueued: String get() = formatStrings.formatStatusQueued
  val formatStatusMissingFile: String get() = formatStrings.formatStatusMissingFile
  val formatStatusOpenInReader: String get() = formatStrings.formatStatusOpenInReader
  val openFormatLabel: String get() = formatStrings.openFormatLabel
  val reDownloadFormatLabel: String get() = formatStrings.reDownloadFormatLabel
  val formatRemovedMsgFormat: String get() = formatStrings.formatRemovedMsgFormat
  val formatBlockedInReaderMsgFormat: String get() = formatStrings.formatBlockedInReaderMsgFormat
  val noDownloadedFormatsHint: String get() = formatStrings.noDownloadedFormatsHint
  val activeQueuedCountFormat: String get() = formatStrings.activeQueuedCountFormat
  val otherFormatsAndDataPreservedNote: String get() = formatStrings.otherFormatsAndDataPreservedNote

  fun sortOptionLabel(option: com.example.core.model.SortOption): String =
    when (option) {
      com.example.core.model.SortOption.RELEVANCE -> sortMostRelevant
      com.example.core.model.SortOption.MOST_LIKED -> sortMostLiked
      com.example.core.model.SortOption.MOST_VIEWED -> sortMostViewed
      com.example.core.model.SortOption.MOST_DOWNLOADED -> sortMostDownloaded
      com.example.core.model.SortOption.HIGHEST_RATED -> sortHighestRated
      com.example.core.model.SortOption.MOST_CITED -> sortMostCited
      com.example.core.model.SortOption.DATE_DESC -> sortNewestFirst
      com.example.core.model.SortOption.POPULARITY -> sortMostPopular
      com.example.core.model.SortOption.TITLE_ASC -> sortTitleAsc
      com.example.core.model.SortOption.AUTHOR_ASC -> sortAuthorAsc
      com.example.core.model.SortOption.DATE_ASC -> sortOldestFirst
    }

  fun restrictedCategoryLabel(cat: com.example.core.filter.RestrictedContentCategory): String =
    when (cat) {
      com.example.core.filter.RestrictedContentCategory.ATHEISM_ADVOCACY -> restrictedCatAtheismAdvocacy
      com.example.core.filter.RestrictedContentCategory.ANTI_RELIGIOUS_PROPAGANDA -> restrictedCatAntiReligiousPropaganda
      com.example.core.filter.RestrictedContentCategory.REJECTION_OF_RELIGIOUS_BELIEFS -> restrictedCatRejectionOfBeliefs
    }

  fun islamicFilterModeLabelFor(mode: com.example.core.filter.IslamicFilterMode): String =
    when (mode) {
      com.example.core.filter.IslamicFilterMode.SHOW_ALL -> islamicFilterModeShowAll
      com.example.core.filter.IslamicFilterMode.MARK_RESTRICTED -> islamicFilterModeMarkRestricted
      com.example.core.filter.IslamicFilterMode.HIDE_RESTRICTED -> islamicFilterModeHideRestricted
    }

  fun categoryLabel(cat: BookCategory, lang: AppLanguage): String =
    when (lang) {
      AppLanguage.ARABIC -> cat.labelAr
      AppLanguage.FRENCH -> cat.labelFr
      AppLanguage.ENGLISH -> cat.labelEn
    }

  fun libraryCategoryTitle(cat: LibraryCategory, lang: AppLanguage): String =
    when (lang) {
      AppLanguage.ARABIC -> cat.titleAr
      AppLanguage.FRENCH -> cat.titleFr
      AppLanguage.ENGLISH -> cat.titleEn
    }

  fun libraryCategoryDesc(cat: LibraryCategory, lang: AppLanguage): String =
    when (lang) {
      AppLanguage.ARABIC -> cat.descAr
      AppLanguage.FRENCH -> cat.descFr
      AppLanguage.ENGLISH -> cat.descEn
    }

  fun accessTypeLabel(type: SourceAccessType): String =
    when (type) {
      SourceAccessType.PUBLIC_DOMAIN -> accessPublicDomain
      SourceAccessType.OPEN_ACCESS -> accessOpenAccess
      SourceAccessType.FREE -> accessFree
      SourceAccessType.RESTRICTED -> accessRestricted
    }

  fun localizeAccessLabel(raw: String): String =
    when (raw.trim().lowercase()) {
      "public domain" -> accessPublicDomain
      "open access" -> accessOpenAccess
      "free" -> accessFree
      "restricted" -> accessRestricted
      else -> raw
    }

  fun statusLabel(status: SourceFunctionalityStatus): String =
    when (status) {
      SourceFunctionalityStatus.FULLY_FUNCTIONAL -> statusFunctional
      SourceFunctionalityStatus.SEARCH_ONLY -> statusSearchOnly
      SourceFunctionalityStatus.RESTRICTED -> statusRestricted
      SourceFunctionalityStatus.UNAVAILABLE -> statusUnavailable
    }

  fun bookAvailabilityLabel(state: BookAvailabilityState): String =
    when (state) {
      BookAvailabilityState.AVAILABLE_OFFLINE -> availableOffline
      BookAvailabilityState.DOWNLOADABLE -> downloadableLabel
      BookAvailabilityState.AVAILABLE_ONLINE -> availableOnline
      BookAvailabilityState.PROVIDER_RESTRICTED -> providerRestrictedLabel
    }

  fun syncStatusLabel(status: SyncStatusBadge): String =
    when (inferredLanguage()) {
      AppLanguage.ARABIC ->
        when (status) {
          SyncStatusBadge.SIGNED_OUT -> "غير مسجّل (محلي فقط)"
          SyncStatusBadge.DISABLED -> "المزامنة متوقفة مؤقتاً"
          SyncStatusBadge.SYNCING -> "جاري المزامنة…"
          SyncStatusBadge.SYNCED -> "تمت المزامنة سحابياً"
          SyncStatusBadge.OFFLINE_QUEUED -> "غير متصل — تغييرات بالانتظار"
          SyncStatusBadge.ERROR -> "تتطلب المزامنة انتباهاً"
        }
      AppLanguage.FRENCH ->
        when (status) {
          SyncStatusBadge.SIGNED_OUT -> "Déconnecté (local uniquement)"
          SyncStatusBadge.DISABLED -> "Synchro cloud en pause"
          SyncStatusBadge.SYNCING -> "Synchronisation…"
          SyncStatusBadge.SYNCED -> "Synchronisé dans le cloud"
          SyncStatusBadge.OFFLINE_QUEUED -> "Hors ligne — modifications en file"
          SyncStatusBadge.ERROR -> "Attention requise pour la synchro"
        }
      AppLanguage.ENGLISH -> status.label
    }

  fun translationDisplayLabel(mode: TranslationDisplayMode): String =
    when (inferredLanguage()) {
      AppLanguage.ARABIC ->
        when (mode) {
          TranslationDisplayMode.INLINE -> "مدمج"
          TranslationDisplayMode.OVERLAY -> "نافذة عائمة"
          TranslationDisplayMode.BILINGUAL -> "ثنائي اللغة"
        }
      AppLanguage.FRENCH ->
        when (mode) {
          TranslationDisplayMode.INLINE -> "En ligne"
          TranslationDisplayMode.OVERLAY -> "Superposé"
          TranslationDisplayMode.BILINGUAL -> "Bilingue"
        }
      AppLanguage.ENGLISH -> mode.label
    }

  fun accentTitle(accent: AccentTheme): String =
    when (inferredLanguage()) {
      AppLanguage.ARABIC ->
        when (accent) {
          AccentTheme.AYNOX_VIOLET -> "AYNOX منتصف الليل"
          AccentTheme.AMOLED_BLACK -> "أسود AMOLED"
          AccentTheme.OCEAN_BLUE -> "أزرق المحيط"
          AccentTheme.EMERALD -> "أخضر زمردي"
          AccentTheme.ROYAL_VIOLET -> "بنفسجي ملكي"
          AccentTheme.SUNSET_GLOW -> "وهج الغروب"
          AccentTheme.CRIMSON_PINK -> "وردي ناعم"
          AccentTheme.ARCTIC_ICE -> "جليد القطب"
          AccentTheme.FOREST_GREEN -> "أخضر الغابة"
          AccentTheme.DESERT_SAND -> "رمال الصحراء"
          AccentTheme.LAVENDER_DREAM -> "حلم الخزامى"
          AccentTheme.GRAPHITE -> "جرافيت داكن"
          AccentTheme.NORDIC_LIGHT -> "نور الشمال"
          AccentTheme.CRIMSON_RED -> "أحمر قرمزي"
          AccentTheme.GOLDEN_LUXURY -> "ذهبي فاخر"
          AccentTheme.CYBER_NEON -> "سايبر نيون"
          AccentTheme.COFFEE_HOUSE -> "بيت القهوة"
          AccentTheme.PAPER_WHITE -> "أبيض ورقي"
          AccentTheme.INDIGO -> "نيلي ملكي"
          AccentTheme.AMBER -> "كهرماني دافئ"
          AccentTheme.TERRACOTTA -> "تيراكوتا"
        }
      AppLanguage.FRENCH ->
        when (accent) {
          AccentTheme.AYNOX_VIOLET -> "AYNOX Minuit"
          AccentTheme.AMOLED_BLACK -> "Noir AMOLED"
          AccentTheme.OCEAN_BLUE -> "Bleu Océan"
          AccentTheme.EMERALD -> "Vert Émeraude"
          AccentTheme.ROYAL_VIOLET -> "Violet Royal"
          AccentTheme.SUNSET_GLOW -> "Lueur d'Aurore"
          AccentTheme.CRIMSON_PINK -> "Rose Poudré"
          AccentTheme.ARCTIC_ICE -> "Glace Arctique"
          AccentTheme.FOREST_GREEN -> "Vert Forêt"
          AccentTheme.DESERT_SAND -> "Sable du Désert"
          AccentTheme.LAVENDER_DREAM -> "Rêve Lavande"
          AccentTheme.GRAPHITE -> "Graphite"
          AccentTheme.NORDIC_LIGHT -> "Lumière Nordique"
          AccentTheme.CRIMSON_RED -> "Rouge Carmin"
          AccentTheme.GOLDEN_LUXURY -> "Or Luxueux"
          AccentTheme.CYBER_NEON -> "Cyber Néon"
          AccentTheme.COFFEE_HOUSE -> "Café Crème"
          AccentTheme.PAPER_WHITE -> "Papier Blanc"
          AccentTheme.INDIGO -> "Indigo Royal"
          AccentTheme.AMBER -> "Ambre Chaleureux"
          AccentTheme.TERRACOTTA -> "Terre Cuite"
        }
      AppLanguage.ENGLISH -> accent.label
    }

  fun accentShortLabel(accent: AccentTheme): String =
    when (inferredLanguage()) {
      AppLanguage.ARABIC ->
        when (accent) {
          AccentTheme.AYNOX_VIOLET -> "AYNOX"
          AccentTheme.AMOLED_BLACK -> "AMOLED"
          AccentTheme.OCEAN_BLUE -> "محيطي"
          AccentTheme.EMERALD -> "زمردي"
          AccentTheme.ROYAL_VIOLET -> "ملكي"
          AccentTheme.SUNSET_GLOW -> "غروب"
          AccentTheme.CRIMSON_PINK -> "وردي"
          AccentTheme.ARCTIC_ICE -> "جليدي"
          AccentTheme.FOREST_GREEN -> "غابة"
          AccentTheme.DESERT_SAND -> "رملي"
          AccentTheme.LAVENDER_DREAM -> "خزامى"
          AccentTheme.GRAPHITE -> "جرافيت"
          AccentTheme.NORDIC_LIGHT -> "نوردي"
          AccentTheme.CRIMSON_RED -> "قرمزي"
          AccentTheme.GOLDEN_LUXURY -> "ذهبي"
          AccentTheme.CYBER_NEON -> "نيون"
          AccentTheme.COFFEE_HOUSE -> "قهوة"
          AccentTheme.PAPER_WHITE -> "ورقي"
          AccentTheme.INDIGO -> "نيلي"
          AccentTheme.AMBER -> "كهرماني"
          AccentTheme.TERRACOTTA -> "طيني"
        }
      AppLanguage.FRENCH ->
        when (accent) {
          AccentTheme.AYNOX_VIOLET -> "AYNOX"
          AccentTheme.AMOLED_BLACK -> "AMOLED"
          AccentTheme.OCEAN_BLUE -> "Océan"
          AccentTheme.EMERALD -> "Émeraude"
          AccentTheme.ROYAL_VIOLET -> "Violet"
          AccentTheme.SUNSET_GLOW -> "Aurore"
          AccentTheme.CRIMSON_PINK -> "Rose"
          AccentTheme.ARCTIC_ICE -> "Arctique"
          AccentTheme.FOREST_GREEN -> "Forêt"
          AccentTheme.DESERT_SAND -> "Sable"
          AccentTheme.LAVENDER_DREAM -> "Lavande"
          AccentTheme.GRAPHITE -> "Graphite"
          AccentTheme.NORDIC_LIGHT -> "Nordique"
          AccentTheme.CRIMSON_RED -> "Carmin"
          AccentTheme.GOLDEN_LUXURY -> "Or"
          AccentTheme.CYBER_NEON -> "Néon"
          AccentTheme.COFFEE_HOUSE -> "Café"
          AccentTheme.PAPER_WHITE -> "Papier"
          AccentTheme.INDIGO -> "Indigo"
          AccentTheme.AMBER -> "Ambre"
          AccentTheme.TERRACOTTA -> "Terre"
        }
      AppLanguage.ENGLISH -> accent.label.substringBefore(' ')
    }

  fun readerFontLabel(font: ReaderFontChoice): String =
    when (inferredLanguage()) {
      AppLanguage.ARABIC ->
        when (font) {
          ReaderFontChoice.SERIF -> "Playfair Serif"
          ReaderFontChoice.SANS -> "Plus Jakarta Sans"
          ReaderFontChoice.ARABIC_AMIRI -> "أميري (عربي)"
          ReaderFontChoice.ARABIC_CAIRO -> "القاهرة (عربي)"
          ReaderFontChoice.ARABIC_NOTO_NASKH -> "نوتو نسخ (عربي)"
        }
      AppLanguage.FRENCH ->
        when (font) {
          ReaderFontChoice.SERIF -> "Playfair Serif"
          ReaderFontChoice.SANS -> "Plus Jakarta Sans"
          ReaderFontChoice.ARABIC_AMIRI -> "Amiri Arabe"
          ReaderFontChoice.ARABIC_CAIRO -> "Cairo Arabe"
          ReaderFontChoice.ARABIC_NOTO_NASKH -> "Noto Naskh Arabe"
        }
      AppLanguage.ENGLISH -> font.label
    }

  fun readerThemeLabel(mode: ReaderThemeMode): String =
    when (inferredLanguage()) {
      AppLanguage.ARABIC ->
        when (mode) {
          ReaderThemeMode.PAPER -> "ورقي"
          ReaderThemeMode.SEPIA -> "سيبيا"
          ReaderThemeMode.MIDNIGHT -> "ليلي"
          ReaderThemeMode.EMERALD -> "زمردي"
          ReaderThemeMode.CUSTOM -> "مخصص"
        }
      AppLanguage.FRENCH ->
        when (mode) {
          ReaderThemeMode.PAPER -> "Papier"
          ReaderThemeMode.SEPIA -> "Sépia"
          ReaderThemeMode.MIDNIGHT -> "Minuit"
          ReaderThemeMode.EMERALD -> "Émeraude"
          ReaderThemeMode.CUSTOM -> "Personnalisé"
        }
      AppLanguage.ENGLISH -> mode.label
    }

  fun pageTurnStyleLabel(style: PageTurnStyle): String =
    when (inferredLanguage()) {
      AppLanguage.ARABIC ->
        when (style) {
          PageTurnStyle.CURL -> "طي الصفحة"
          PageTurnStyle.SLIDE -> "انزلاق سلس"
          PageTurnStyle.SCROLL -> "تمرير عمودي"
        }
      AppLanguage.FRENCH ->
        when (style) {
          PageTurnStyle.CURL -> "Page tournée"
          PageTurnStyle.SLIDE -> "Glissement"
          PageTurnStyle.SCROLL -> "Défilement"
        }
      AppLanguage.ENGLISH -> style.label
    }

  fun readingDirectionLabel(dir: ReadingDirectionMode): String =
    when (inferredLanguage()) {
      AppLanguage.ARABIC ->
        when (dir) {
          ReadingDirectionMode.AUTO -> "تلقائي"
          ReadingDirectionMode.LTR -> "يسار ← يمين"
          ReadingDirectionMode.RTL -> "يمين ← يسار"
        }
      AppLanguage.FRENCH ->
        when (dir) {
          ReadingDirectionMode.AUTO -> "Auto"
          ReadingDirectionMode.LTR -> "Gauche à droite"
          ReadingDirectionMode.RTL -> "Droite à gauche"
        }
      AppLanguage.ENGLISH -> dir.label
    }

  fun inferredLanguage(): AppLanguage =
    when (tabExplore) {
      "اكتشف" -> AppLanguage.ARABIC
      "Découvrir" -> AppLanguage.FRENCH
      else -> AppLanguage.ENGLISH
    }
}

val EnglishStrings =
  AynoxStrings(
    appName = "AYNOX-Library",
    tabHome = "Home",
    tabExplore = "Discover",
    tabLibrary = "Library",
    tabDownloads = "Downloads",
    tabSettings = "Profile",
    greetingMorning = "Good morning",
    greetingAfternoon = "Good afternoon",
    greetingEvening = "Good evening",
    continueReading = "Continue Reading",
    recommendedForYou = "Recommended For You",
    popularBooks = "Popular Books",
    freeLibrary = "Free Library",
    premiumLibrary = "Premium Library",
    recentlyAdded = "Recently Added",
    categories = "Browse Categories",
    viewAll = "View all",
    searchHint = "Search title, author, ISBN, publisher, or subject…",
    searchPremiumHint = "Search commercial ebooks, authors, ISBN…",
    exploreAll = "All Sources",
    exploreFree = "Free Libraries",
    explorePremium = "Premium Storefronts",
    offlineBanner = "Offline Mode — Showing cached results & downloaded books",
    retry = "Retry",
    cancel = "Cancel",
    save = "Save",
    delete = "Delete",
    close = "Close",
    create = "Create",
    rename = "Rename",
    download = "Download",
    readOffline = "Read Offline",
    openOffline = "Open Offline",
    bookDetails = "Book Details",
    myLibraryTitle = "My Library",
    favorites = "Favorites",
    downloaded = "Downloaded",
    imported = "Imported",
    history = "History",
    collections = "Collections",
    newCollection = "New Collection",
    importBook = "Import Book",
    downloadsTitle = "Download Manager",
    noDownloadsTitle = "No Active Downloads",
    noDownloadsHint = "Books you download from Discover appear here with live progress, pause/resume (when supported), and retry.",
    pause = "Pause",
    resume = "Resume",
    settingsTitle = "Profile & Settings",
    appearanceSection = "Appearance",
    themeSystem = "System",
    themeLight = "Light",
    themeDark = "Dark",
    accentColor = "Accent Theme",
    languageSection = "Interface Language",
    readingPrefsSection = "Reading Defaults",
    storageSection = "Storage & Cache",
    clearCache = "Clear Search Cache",
    privacySection = "Privacy & Annotations",
    clearSearchHistory = "Clear Search History",
    exportAnnotations = "Export Highlights & Notes (JSON)",
    aboutSection = "About AYNOX-Library",
    online = "Online",
    offline = "Offline",
    emptyLibraryTitle = "Your Personal Shelf is Empty",
    emptyLibraryHint = "Download books from Discover, favorite titles, or import local EPUB, PDF, HTML, and TXT files.",
    addToCollection = "Add to Collection",
    shareBook = "Share Book",
    officialStore = "Official Storefront",
    webPreview = "Web Preview",
    noInternetCachedError = "You are offline and no cached results exist for this query.",
    filtersTitle = "Filters",
    resetAll = "Reset all",
    applyFilters = "Apply filters",
    aiAssistantTitle = "AYNOX AI",
    askAiHint = "Ask about this book, recommendations, or study plan…",
    dashboardTitle = "Reading Statistics",
    readingQueue = "To Read",
    compareEditions = "Compare Editions",
    similarBooks = "Similar Books",
    duplicateManager = "Duplicate Manager",
    resetPersonalization = "Reset Personalization Data",
    cacheExpiration = "Search Cache Expiration",
    summarizeChapter = "AI Chapter Summary",
    pagedView = "Paged View",
    scrollingView = "Scrolling View",
    tabAi = "AYNOX AI",
    askYourBook = "Ask Book",
    studyStudio = "Study Studio",
    aiDiscovery = "Discovery",
    summaries = "Summaries",
    quizzes = "Quizzes",
    flashcards = "Flashcards",
    offlineLanguagesTitle = "Offline Languages",
    offlineTranslationSubtitle = "On-Device ML Kit Translation Packs",
    cloudSyncTitle = "Cloud Sync & Account",
    signInGoogle = "Sign in with Google",
    signOut = "Sign Out",
    syncNow = "Sync Now",
    ctxTranslate = "Translate",
    ctxExplain = "Explain",
    ctxDefine = "Define",
    ctxCopy = "Copy",
    ctxHighlight = "Highlight",
    ctxAskAi = "Ask AI",
    myShelves = "My Shelves",
    editShelf = "Edit Shelf",
    shelfColor = "Shelf Color",
    shelfCover = "Shelf Cover",
    chooseFromGallery = "From Gallery",
    quickTemplates = "Quick Shelves",
    booksCountSuffix = "books",
    dragToReorderHint = "Long-press & drag or tap arrows to reorder",
    allBooksSection = "All Books",
    personalizationTitle = "Theme & Personalization",
    appWallpaper = "App Wallpaper",
    appFontLabel = "Interface Font",
    readerFontLabel = "Reader Font",
    fontSizeLabel = "Font Size",
    lineSpacingLabel = "Line Spacing",
    marginsLabel = "Margins",
    readerBgLabel = "Reader Background",
    readerTextColorLabel = "Reader Text Color",
    livePreviewLabel = "Live Preview",
    saveChangesLabel = "Save Changes",
    restoreDefaultsLabel = "Restore Defaults",
    currentlyReadingLabel = "Currently Reading",
    quickStatsLabel = "Quick Statistics",
    booksCompletedLabel = "Completed",
    hoursReadLabel = "Hours Read",
    pagesReadLabel = "Pages",
    streakDaysLabel = "Day Streak",
    customizeBtnLabel = "Personalize",
    readingNow = "Reading Now",
    readNow = "Read Now",
    downloadAndRead = "Download & Read",
    removeFromReadingNow = "Remove from Reading Now",
    manageSources = "Manage Sources",
    positionPageFormat = "Page %d / %d",
    positionChapterFormat = "Ch %d / %d",
    searchAllLibraries = "Search All Libraries",
    cancelSearch = "Cancel Search",
    discoverReadyTitle = "Ready to Search Libraries",
    discoverReadyHint = "Type a title, author, subject, or tap a topic below to query 5–8 smart sources fast — or enable Search All Libraries.",
    enableAllSources = "Enable All",
    disableAllSources = "Disable All",
    browseLibraryCategories = "Library Categories",
    sourcesCountFormat = "%d sources",
    featuredSourcesLabel = "Featured Libraries",
    allSourcesInCategory = "Included Libraries",
    browseFeaturedCategoryBooks = "Explore Top Books",
    searchWithinCategoryHint = "Search within %s…",
    backToCategories = "All Categories",
    accessPublicDomain = "Public Domain",
    accessOpenAccess = "Open Access",
    accessFree = "Free",
    accessRestricted = "Restricted",
    statusFunctional = "Full Read/Download",
    statusSearchOnly = "Metadata / Web",
    statusRestricted = "Auth Required",
    statusUnavailable = "Unavailable",
    presetsLabel = "Quick Presets",
    presetMath = "Mathematics",
    presetProgramming = "Programming",
    presetArabic = "Arabic",
    presetFrench = "French",
    presetEnglish = "English",
    presetAcademic = "Academic",
    onlineOnly = "Online Only",
    availableOnline = "Available Online",
    availableOffline = "Available Offline",
    offlineReady = "Offline Ready",
    downloadableLabel = "Downloadable",
    providerRestrictedLabel = "Provider-Restricted",
    freeLabel = "Free",
    premiumLabel = "Premium",
    cachedStatusTag = "Cached",
    openOfficialSource = "Open Official Source",
    printBook = "Print Book",
    savePrintablePdf = "Save / Export Printable PDF",
    printingPreparing = "Preparing printable layout…",
    printServiceUnavailable = "System print service is unavailable on this device. You can save a formatted printable PDF instead.",
    printDrmBlocked = "Printing is disabled by publisher or DRM restrictions for this edition.",
    extra =
      AynoxExtraStrings(
        sourceFormat = "Source: %s",
        alsoIndexedOnFormat = "Also indexed on: %s",
        tabOverview = "Overview",
        tabSummary = "Summary",
        tabAbout = "About",
        readMatchScoreLabel = "Your Read Match Score",
        downloadPausedFormat = "Download paused (%d KB saved). Manage in Downloads tab.",
        availableOfflineFormats = "Available Offline Formats",
        drmNoticeText = "This commercial or lending edition uses publisher DRM or store checkout. Use the official storefront button below.",
        moreByAuthorFormat = "More by %s",
        inToReadQueue = "In To-Read Queue",
        addToQueue = "Add to Queue",
        viewComparison = "View Comparison",
        noSynopsisFormat = "No synopsis provided by %s.",
        subjectsLabel = "Subjects",
        metaProvider = "Provider",
        metaAvailability = "Availability",
        metaLanguage = "Language",
        metaPublisher = "Publisher",
        metaPublished = "Published",
        metaPages = "Pages",
        metaLicense = "License",
        metaFileSize = "File Size",
        metaPrice = "Price",
        metaAlsoOn = "Also On",
        createCollectionHint = "Create a collection below to organize this book.",
        localReaderProfile = "AYNOX Local Reader Profile",
        editLabel = "Edit",
        pendingOpsFormat = "%d queued",
        lastSyncedFormat = "Last synced: %s • %d records merged",
        googleSyncBenefit = "Sign in with Google to sync reading progress, highlights, bookmarks, AI summaries, quizzes, and flashcards across devices.",
        autoCloudSync = "Auto Cloud Sync",
        offlineSyncQueueHint = "Offline: changes queue locally and sync automatically online.",
        translationPackSummaryFormat = "%s • %d packs installed (~%d MB) • Target: %s",
        cachedTranslationsFormat = "Cached translations: %d items (%s)",
        defaultTranslationDisplay = "Default Translation Display",
        clearShortCache = "Clear Cache",
        defaultFontLabel = "Default Font",
        defaultBackgroundLabel = "Default Background",
        defaultPageTurnLabel = "Default Page-Turn Animation",
        defaultReadingDirectionLabel = "Default Reading Direction",
        storageBreakdownFormat = "Books: %s • Covers: %s • Temp Cache: %s",
        appVersionLine = "AYNOX-Library • Version 1.0.0",
        developerBrandLine = "Developer & Brand: AYNOX",
        licensesLabel = "Licenses",
        profileNameLabel = "Profile Name",
        displayNameLabel = "Display Name",
        confirmClearSearchHistoryMsg = "Remove all saved recent search terms from this device?",
        confirmResetPersonalizationMsg = "Clear dismissed recommendations, reading session logs, and preferred categories? Downloaded books and notes stay safe.",
        openSourceAttributionsTitle = "Open-Source & Provider Attributions",
        coverImageContentDescFormat = "%s cover",
        drmProtectedDesc = "DRM or storefront access",
        removeFromQueueDesc = "Remove from To Read",
        addToQueueDesc = "Add to To Read",
        removeFromCompareDesc = "Remove from compare",
        compareEditionDesc = "Compare edition",
        queuedStatusLabel = "Queued…",
        infoBtnLabel = "Info",
        authRequiredShort = "Auth",
        didYouMeanFormat = "Did you mean: %s?",
        showingResultsForFormat = "Showing results for \"%s\"",
        searchInsteadForFormat = "Search instead for \"%s\"",
        noExactMatchesTitle = "No exact matches found",
        noExactMatchesHint = "Check the spelling, search your original term, or review broader related results below.",
        exactMatchesHeaderFormat = "Exact & Course Matches (%d)",
        broaderRelatedHeaderFormat = "Broader Related Results (%d)",
        changePhotoLabel = "Change Photo",
        removePhotoLabel = "Remove Photo",
        cropPhotoTitle = "Crop Profile Photo",
        zoomLabel = "Zoom",
        cropDragHint = "Drag to position, slide to zoom",
        photoUpdatedMsg = "Profile photo updated.",
        photoRemovedMsg = "Profile photo removed.",
        localAiTitle = "Local On-Device AI",
        localModelsTab = "Local Models",
        localAiPrivacyHint = "100% On-Device — Your chats and books stay private on this device.",
        availableStorageFormat = "Available storage: %s",
        deviceRamFormat = "Device RAM: %d MB",
        activeModelLabel = "Active Model",
        noModelInstalledHint = "No local model downloaded yet. Download one manually below or use built-in offline study tools.",
        installUseModel = "Activate",
        activeChipLabel = "Active",
        insufficientRamWarning = "Insufficient RAM for this model",
        insufficientStorageWarning = "Not enough free storage",
        verifyingChecksumLabel = "Verifying file integrity…",
        mathHelpPromptLabel = "Math Help",
        codeHelpPromptLabel = "Programming",
        studyQuestionsPromptLabel = "Study Questions",
        explainTextPromptLabel = "Explain Text",
        localChatModeLabel = "Local Chat",
        bookAdvisorModeLabel = "Book Advisor",
        stopGeneratingLabel = "Stop",
        clearChatLabel = "Clear chat",
        localThinkingLabel = "Model is thinking…",
        localGeneratingFormat = "Generating with %s…",
        catContinueReading = "Continue Reading",
        catRecentlyAdded = "Recently Added",
        catFreeBooks = "Free Books",
        catMathematics = "Mathematics",
        catPsychology = "Psychology",
        catCsProgramming = "Computer Science & Programming",
        catEngineeringTech = "Engineering & Technology",
        catPhysics = "Physics",
        catLiteratureNovels = "Literature & Novels",
        catHistory = "History",
        catPhilosophy = "Philosophy",
        catLanguages = "Languages",
        catIslamicStudies = "Islamic Studies",
        catPopularAcademic = "Popular Academic Books",
        catRecommendedBooks = "Recommended Books",
        discoverCuratedBooksCta = "Refresh Catalog Shelves",
        seeAllInDiscover = "Search more in Discover",
        loadingShelvesHint = "Loading curated books automatically…",
        loadingMoreBooks = "Loading more books…",
        updatingLibraryBackground = "Updating library shelves…",
        offlineEmptyShelfHint = "You are offline. Connect to load live books or browse your downloaded library.",
        zoomInLabel = "Zoom in",
        zoomOutLabel = "Zoom out",
        resetZoomFitLabel = "Fit",
        resetTextSizeLabel = "Reset",
        textSizeLabel = "Text Size",
        themeGalleryTitle = "Theme Gallery",
        themeGallerySubtitle = "%d signature themes • Live preview before applying",
        openThemeGalleryCta = "Explore Theme Gallery (%d Themes)",
        instantLivePreview = "Instant Live Preview",
        previewingThemeFormat = "Previewing: %s",
        applyThemeLabel = "Apply Theme",
        cancelPreviewLabel = "Cancel Preview",
        activeThemeBadge = "Selected",
        customAccentTitle = "Custom Accent Color",
        customAccentHexHint = "#RRGGBB (e.g. #7C4DFF)",
        invalidHexWarning = "Enter a valid 6-digit hex like #10B981",
        applyHexLabel = "Apply Hex",
        resetCustomAccent = "Reset Accent",
        signatureDarkTag = "Dark",
        signatureLightTag = "Light",
        themeAppliedMsgFormat = "Applied \"%s\" theme.",
        appThemeDefaultsRestoredMsg = "App theme restored to defaults. Reader settings kept unchanged.",
        islamicAllSubcategory = "All",
        islamicSubQuranTafsir = "Quran & Tafsir",
        islamicSubHadithSunnah = "Hadith & Sunnah",
        islamicSubFiqh = "Jurisprudence (Fiqh)",
        islamicSubHistory = "Islamic History",
        islamicSubAqeedah = "Aqeedah",
        islamicSubClassicalHeritage = "Arabic & Classical Heritage",
        islamicSubAcademic = "Islamic Academic Studies",
        aboutTitle = "About AYNOX-Library",
        openAboutPage = "Explore Product Overview",
        aboutTagline = "Offline-First Multilingual Digital Library & Private Reader",
        aboutDescription = "Discover and read public-domain, open-access, and local EPUB, PDF, HTML, and TXT books with 3D page curl, Arabic RTL typography, offline ML Kit translation, and 100% on-device AI tools.",
        aboutVersionBuildFormat = "Version %s (Build %d)",
        aboutFeaturesTitle = "Key Capabilities",
        aboutFeatureSourcesTitleFormat = "%d+ Verified Library Sources",
        aboutFeatureSourcesDescFormat = "Organized across %d academic, technical, Arabic, French, English, and literature categories.",
        aboutFeatureReaderTitle = "EPUB, PDF, HTML & TXT Reader",
        aboutFeatureReaderDesc = "Includes 3D page curl, Arabic RTL reflow, typography themes, highlights, bookmarks, and PDF image zoom customization.",
        aboutFeatureLocalAiTitle = "100% On-Device AYNOX AI",
        aboutFeatureLocalAiDesc = "Runs downloadable LiteRT-LM models and local RAG study tools privately on your device without sending chats to cloud AI.",
        aboutFeatureTranslationTitle = "Offline ML Kit Translation",
        aboutFeatureTranslationDesc = "Instant inline, bilingual, or overlay translation after one-time language pack downloads.",
        aboutFeatureShelvesTitle = "Custom Shelves, Stats & Sync",
        aboutFeatureShelvesDesc = "Organize reading collections, track reading time, and optionally sync annotations via Google Sign-In.",
        aboutLanguagesTitle = "Supported Interface & Book Languages",
        aboutPrivacyTitle = "Local AI & Data Privacy",
        aboutPrivacyBody = "AYNOX AI runs completely on your device. Conversations, study prompts, and book passages stay on local storage and are never forwarded to external cloud LLM APIs. Cloud sync is optional and gated by Google Sign-In.",
        aboutStorageTitle = "Offline Storage & Cache",
        aboutLicensesBtnLabel = "View Open-Source & Catalog Licenses",
        aboutDeveloperTitle = "Developer & Brand",
        aboutDeveloperRole = "Designed and engineered by AYNOX",
        pdfZoomCustomizeTitle = "Image & PDF Zoom",
        pdfFitModeLabel = "Page Fit Mode",
        pdfFitPageLabel = "Fit Page",
        pdfFitWidthLabel = "Fit Width",
        pdfMaxZoomFormat = "Max Zoom Limit: %.1fx",
        pdfDoubleTapZoomFormat = "Double-Tap Zoom: %.1fx",
        pdfRotationFormat = "Rotation: %d°",
        pdfRotateClockwiseLabel = "Rotate 90°",
        pdfResetZoomImagePrefsLabel = "Reset Image Settings",
        pdfZoomCustomizeBtnDesc = "Customize PDF zoom and rotation",
        pdfPanUpDesc = "Pan up",
        pdfPanDownDesc = "Pan down",
        pdfPanLeftDesc = "Pan left",
        pdfPanRightDesc = "Pan right",
        availableBooksCountFormat = "%d books",
        islamicFilterSectionTitle = "Islamic Content Filter",
        islamicFilterPrivacySubtitle = "Stored locally on your device only. Never uploaded or shared.",
        islamicFilterModeLabel = "Filter Mode",
        islamicFilterModeShowAll = "Show All",
        islamicFilterModeMarkRestricted = "Mark Restricted",
        islamicFilterModeHideRestricted = "Hide Restricted",
        islamicFilterCategoriesTitle = "Restricted Content Categories",
        restrictedCatAtheismAdvocacy = "Atheism advocacy",
        restrictedCatAntiReligiousPropaganda = "Anti-religious propaganda",
        restrictedCatRejectionOfBeliefs = "Rejection of religious beliefs",
        customRestrictedTopicsTitle = "Custom Restricted Topics",
        customRestrictedTopicsHint = "Add keyword or topic…",
        addTopicLabel = "Add",
        restrictedBadgeLabel = "Restricted / ممنوع",
        hiddenBooksBannerFormat = "%d book(s) hidden by Islamic Content Filter",
        reviewFilteredBooksLabel = "Review Filtered Books",
        reviewFilteredBooksTitle = "Filtered Books Review",
        reviewFilteredBooksEmpty = "No flagged or hidden books in current view.",
        allowThisBookLabel = "Allow This Book",
        bookOverriddenAllowedLabel = "Allowed (Override)",
        removeOverrideLabel = "Re-apply Filter",
        clearOverridesLabel = "Clear Overrides",
        restoreFilterDefaultsLabel = "Restore Defaults",
        filterDefaultsRestoredMsg = "Restored default Islamic Content Filter settings.",
        classificationReasonFormat = "Flagged for: %s",
        matchedCustomTopicFormat = "Custom topic: %s",
        safeDeleteBookTitle = "Delete Offline Book?",
        safeDeleteBookMessageFormat = "Remove '%s' from device storage? Your reading sessions, bookmarks, and shared files remain intact.",
        deleteOfflineBookLabel = "Delete Book",
        classificationNeutralAcademicNote = "Neutral academic research — kept accessible.",
        classificationReligiousRefutationNote = "Religious discussion / refutation — kept accessible.",
        sortingTitle = "Sorting",
        sortedByFormat = "Sorted by %s",
        sortMostRelevant = "Most Relevant",
        sortMostLiked = "Most Liked",
        sortMostViewed = "Most Viewed",
        sortMostDownloaded = "Most Downloaded",
        sortHighestRated = "Highest Rated",
        sortMostCited = "Most Cited",
        sortNewestFirst = "Newest First",
        sortMostPopular = "Most Popular",
        sortTitleAsc = "Title A–Z",
        sortAuthorAsc = "Author A–Z",
        sortOldestFirst = "Oldest First",
        popularityStatsLabel = "Popularity & Reader Metrics",
        popularityMetricsUnavailable = "Popularity metrics unavailable for this source",
        likesLabel = "Likes",
        viewsLabel = "Views",
        downloadsStatLabel = "Downloads",
        ratingLabel = "Rating",
        citationsReadsLabel = "Citations",
        starsLabel = "Stars",
        readingLogAddsLabel = "Reading Log Adds",
        wantToReadAddsLabel = "Want-to-Read Adds",
        editionsLabel = "Editions",
      ),
  )

val ArabicStrings =
  AynoxStrings(
    appName = "مكتبة AYNOX",
    tabHome = "الرئيسية",
    tabExplore = "اكتشف",
    tabLibrary = "مكتبتي",
    tabDownloads = "التنزيلات",
    tabSettings = "حسابي",
    greetingMorning = "صباح الخير",
    greetingAfternoon = "طاب يومك",
    greetingEvening = "مساء الخير",
    continueReading = "متابعة القراءة",
    recommendedForYou = "مختارات لك",
    popularBooks = "الكتب الأكثر شعبية",
    freeLibrary = "المكتبة المجانية",
    premiumLibrary = "المكتبة المميزة",
    recentlyAdded = "أُضيف حديثاً",
    categories = "تصفح التصنيفات",
    viewAll = "عرض الكل",
    searchHint = "ابحث بالعنوان أو المؤلف أو ISBN أو الناشر أو الموضوع…",
    searchPremiumHint = "ابحث في المتاجر التجارية والمؤلفين وISBN…",
    exploreAll = "كل المصادر",
    exploreFree = "المكتبات المجانية",
    explorePremium = "المتاجر المميزة",
    offlineBanner = "وضع عدم الاتصال — يتم عرض النتائج المخزنة والكتب المحمّلة",
    retry = "إعادة المحاولة",
    cancel = "إلغاء",
    save = "حفظ",
    delete = "حذف",
    close = "إغلاق",
    create = "إنشاء",
    rename = "إعادة تسمية",
    download = "تنزيل",
    readOffline = "قراءة دون إنترنت",
    openOffline = "فتح دون إنترنت",
    bookDetails = "تفاصيل الكتاب",
    myLibraryTitle = "مكتبتي الشخصية",
    favorites = "المفضلة",
    downloaded = "المحمّلة",
    imported = "المستوردة",
    history = "السجل",
    collections = "المجموعات",
    newCollection = "رف جديد",
    importBook = "استيراد كتاب",
    downloadsTitle = "إدارة التنزيلات",
    noDownloadsTitle = "لا توجد تنزيلات نشطة",
    noDownloadsHint = "ستظهر هنا الكتب التي تنزّلها من قسم اكتشف مع التقدم الفوري والإيقاف المؤقت وإعادة المحاولة.",
    pause = "إيقاف مؤقت",
    resume = "استئناف",
    settingsTitle = "الملف الشخصي والإعدادات",
    appearanceSection = "المظهر",
    themeSystem = "تلقائي",
    themeLight = "فاتح",
    themeDark = "داكن",
    accentColor = "ألوان الواجهة",
    languageSection = "لغة الواجهة",
    readingPrefsSection = "إعدادات القراءة الافتراضية",
    storageSection = "التخزين والذاكرة المؤقتة",
    clearCache = "مسح ذاكرة البحث المؤقتة",
    privacySection = "الخصوصية والملاحظات",
    clearSearchHistory = "مسح سجل البحث",
    exportAnnotations = "تصدير التظليلات والملاحظات (JSON)",
    aboutSection = "حول مكتبة AYNOX",
    online = "متصل",
    offline = "غير متصل",
    emptyLibraryTitle = "رفك الشخصي فارغ",
    emptyLibraryHint = "نزّل كتباً من قسم اكتشف أو أضف إلى المفضلة أو استورد ملفات EPUB و PDF و TXT من جهازك.",
    addToCollection = "إضافة إلى رف",
    shareBook = "مشاركة الكتاب",
    officialStore = "المتجر الرسمي",
    webPreview = "معاينة عبر الويب",
    noInternetCachedError = "أنت غير متصل بالإنترنت ولا توجد نتائج مخزنة لهذا البحث.",
    filtersTitle = "التصفية",
    resetAll = "إعادة ضبط الكل",
    applyFilters = "تطبيق الفلاتر",
    aiAssistantTitle = "مساعد AYNOX",
    askAiHint = "اسأل عن كتابك أو اطلب ترشيحات أو خطة دراسة…",
    dashboardTitle = "إحصائيات القراءة",
    readingQueue = "للقراءة لاحقاً",
    compareEditions = "مقارنة الإصدارات",
    similarBooks = "كتب مشابهة",
    duplicateManager = "إدارة التكرارات",
    resetPersonalization = "إعادة ضبط بيانات التخصيص",
    cacheExpiration = "مدة صلاحية ذاكرة البحث",
    summarizeChapter = "ملخص الفصل بالذكاء الاصطناعي",
    pagedView = "عرض الصفحات",
    scrollingView = "التمرير المستمر",
    tabAi = "AYNOX AI",
    askYourBook = "اسأل كتابك",
    studyStudio = "أدوات الدراسة",
    aiDiscovery = "الاكتشاف الذكي",
    summaries = "الملخصات",
    quizzes = "الاختبارات",
    flashcards = "البطاقات",
    offlineLanguagesTitle = "لغات الترجمة دون إنترنت",
    offlineTranslationSubtitle = "حزم الترجمة المحلية ML Kit",
    cloudSyncTitle = "المزامنة السحابية والحساب",
    signInGoogle = "تسجيل الدخول عبر Google",
    signOut = "تسجيل الخروج",
    syncNow = "مزامنة الآن",
    ctxTranslate = "ترجمة",
    ctxExplain = "شرح مبسط",
    ctxDefine = "تعريف",
    ctxCopy = "نسخ",
    ctxHighlight = "تظليل",
    ctxAskAi = "اسأل AI",
    myShelves = "رفوفي",
    editShelf = "تعديل الرف",
    shelfColor = "لون الرف",
    shelfCover = "غلاف الرف",
    chooseFromGallery = "اختيار صورة",
    quickTemplates = "مجموعات سريعة",
    booksCountSuffix = "كتاب",
    dragToReorderHint = "اسحب مطولاً أو استخدم الأسهم لترتيب الكتب",
    allBooksSection = "كل الكتب",
    personalizationTitle = "المظهر والتخصيص",
    appWallpaper = "خلفية التطبيق",
    appFontLabel = "خط الواجهة",
    readerFontLabel = "خط القراءة",
    fontSizeLabel = "حجم الخط",
    lineSpacingLabel = "تباعد الأسطر",
    marginsLabel = "هوامش القراءة",
    readerBgLabel = "خلفية القراءة",
    readerTextColorLabel = "لون النص",
    livePreviewLabel = "معاينة فورية",
    saveChangesLabel = "حفظ التغييرات",
    restoreDefaultsLabel = "استعادة الافتراضي",
    currentlyReadingLabel = "قراءة حالياً",
    quickStatsLabel = "إحصائيات سريعة",
    booksCompletedLabel = "كتاب مكتمل",
    hoursReadLabel = "ساعة قراءة",
    pagesReadLabel = "صفحة",
    streakDaysLabel = "أيام متتالية",
    customizeBtnLabel = "تخصيص المظهر",
    readingNow = "يُقرأ الآن",
    readNow = "اقرأ الآن",
    downloadAndRead = "تحميل وقراءة",
    removeFromReadingNow = "إزالة من يُقرأ الآن",
    manageSources = "إدارة المصادر",
    positionPageFormat = "صفحة %d من %d",
    positionChapterFormat = "فصل %d من %d",
    searchAllLibraries = "البحث في جميع المكتبات",
    cancelSearch = "إلغاء البحث",
    discoverReadyTitle = "جاهز للبحث في المكتبات",
    discoverReadyHint = "أدخل عنواناً أو مؤلفاً أو موضوعاً للبحث السريع عبر 5–8 مصادر ذكية، أو فعّل البحث في جميع المكتبات.",
    enableAllSources = "تفعيل الكل",
    disableAllSources = "تعطيل الكل",
    browseLibraryCategories = "تصنيفات المكتبات",
    sourcesCountFormat = "%d مصدر",
    featuredSourcesLabel = "مكتبات مختارة",
    allSourcesInCategory = "المكتبات المصنفة",
    browseFeaturedCategoryBooks = "استكشاف أبرز الكتب",
    searchWithinCategoryHint = "ابحث داخل %s…",
    backToCategories = "كل التصنيفات",
    accessPublicDomain = "ملك عام",
    accessOpenAccess = "وصول مفتوح",
    accessFree = "مجاني",
    accessRestricted = "مقيّد",
    statusFunctional = "كامل المزايا",
    statusSearchOnly = "بحث وبيانات فقط",
    statusRestricted = "يتطلب مصادقة",
    statusUnavailable = "غير متاح",
    presetsLabel = "مجموعات سريعة",
    presetMath = "الرياضيات",
    presetProgramming = "البرمجة",
    presetArabic = "العربية",
    presetFrench = "الفرنسية",
    presetEnglish = "الإنجليزية",
    presetAcademic = "أكاديمي",
    onlineOnly = "عبر الإنترنت فقط",
    availableOnline = "متاح عبر الإنترنت",
    availableOffline = "متاح دون إنترنت",
    offlineReady = "جاهز دون إنترنت",
    downloadableLabel = "قابل للتنزيل",
    providerRestrictedLabel = "مقيّد من المصدر",
    freeLabel = "مجاني",
    premiumLabel = "مميز",
    cachedStatusTag = "مخزن مؤقتاً",
    openOfficialSource = "فتح المصدر الرسمي",
    printBook = "طباعة الكتاب",
    savePrintablePdf = "حفظ / تصدير PDF للطباعة",
    printingPreparing = "جاري تجهيز نسخة الطباعة…",
    printServiceUnavailable = "خدمة الطباعة غير متاحة على هذا الجهاز. يمكنك حفظ نسخة PDF جاهزة للطباعة.",
    printDrmBlocked = "الطباعة غير متاحة لهذا الكتاب بسبب قيود الناشر أو إدارة الحقوق الرقمية.",
    extra =
      AynoxExtraStrings(
        sourceFormat = "المصدر: %s",
        alsoIndexedOnFormat = "مفهرس أيضاً في: %s",
        tabOverview = "نظرة عامة",
        tabSummary = "الملخص",
        tabAbout = "حول الكتاب",
        readMatchScoreLabel = "نسبة توافق القراءة لك",
        downloadPausedFormat = "تم إيقاف التنزيل مؤقتاً (%d كيلوبايت محفوظة). يمكنك إدارته من تبويب التنزيلات.",
        availableOfflineFormats = "الصيغ المتاحة دون إنترنت",
        drmNoticeText = "تستخدم هذه النسخة التجارية أو المستعارة حماية حقوق النشر (DRM) أو الشراء من المتجر. استخدم زر المتجر الرسمي أدناه.",
        moreByAuthorFormat = "المزيد من %s",
        inToReadQueue = "في قائمة القراءة",
        addToQueue = "إضافة للقراءة لاحقاً",
        viewComparison = "عرض المقارنة",
        noSynopsisFormat = "لم يقدّم %s ملخصاً لهذا الكتاب.",
        subjectsLabel = "المواضيع",
        metaProvider = "المصدر",
        metaAvailability = "التوفر",
        metaLanguage = "اللغة",
        metaPublisher = "الناشر",
        metaPublished = "تاريخ النشر",
        metaPages = "الصفحات",
        metaLicense = "الترخيص",
        metaFileSize = "حجم الملف",
        metaPrice = "السعر",
        metaAlsoOn = "متوفر أيضاً في",
        createCollectionHint = "أنشئ رفاً أدناه لتنظيم هذا الكتاب.",
        localReaderProfile = "ملف القارئ المحلي AYNOX",
        editLabel = "تعديل",
        pendingOpsFormat = "%d بالانتظار",
        lastSyncedFormat = "آخر مزامنة: %s • دمج %d سجل",
        googleSyncBenefit = "سجّل الدخول عبر Google لمزامنة تقدم القراءة والتظليلات والإشارات وملخصات الذكاء الاصطناعي والاختبارات والبطاقات بين أجهزتك.",
        autoCloudSync = "مزامنة سحابية تلقائية",
        offlineSyncQueueHint = "غير متصل: تُحفظ التغييرات محلياً وتُزامن تلقائياً عند الاتصال.",
        translationPackSummaryFormat = "%s • %d حزم مثبتة (~%d م.ب) • الهدف: %s",
        cachedTranslationsFormat = "الترجمات المخزنة مؤقتاً: %d عنصر (%s)",
        defaultTranslationDisplay = "عرض الترجمة الافتراضي",
        clearShortCache = "مسح المؤقت",
        defaultFontLabel = "الخط الافتراضي",
        defaultBackgroundLabel = "الخلفية الافتراضية",
        defaultPageTurnLabel = "حركة قلب الصفحات الافتراضية",
        defaultReadingDirectionLabel = "اتجاه القراءة الافتراضي",
        storageBreakdownFormat = "الكتب: %s • الأغلفة: %s • المؤقت: %s",
        appVersionLine = "مكتبة AYNOX • الإصدار 1.0.0",
        developerBrandLine = "المطور والعلامة التجارية: AYNOX",
        licensesLabel = "التراخيص",
        profileNameLabel = "اسم الملف الشخصي",
        displayNameLabel = "الاسم المعروض",
        confirmClearSearchHistoryMsg = "هل تريد إزالة جميع عبارات البحث الأخيرة المحفوظة من هذا الجهاز؟",
        confirmResetPersonalizationMsg = "هل تريد مسح الترشيحات المتجاهلة وسجلات جلسات القراءة والتصنيفات المفضلة؟ ستبقى كتبك المحمّلة وملاحظاتك آمنة.",
        openSourceAttributionsTitle = "التراخيص مفتوحة المصدر ومزودو المكتبات",
        coverImageContentDescFormat = "غلاف %s",
        drmProtectedDesc = "حماية DRM أو وصول من المتجر",
        removeFromQueueDesc = "إزالة من قائمة القراءة",
        addToQueueDesc = "إضافة إلى قائمة القراءة",
        removeFromCompareDesc = "إزالة من المقارنة",
        compareEditionDesc = "مقارنة الإصدار",
        queuedStatusLabel = "في الانتظار…",
        infoBtnLabel = "تفاصيل",
        authRequiredShort = "مصادقة",
        didYouMeanFormat = "هل تقصد: %s؟",
        showingResultsForFormat = "عرض النتائج لـ \"%s\"",
        searchInsteadForFormat = "البحث عن \"%s\" بدلاً من ذلك",
        noExactMatchesTitle = "لم يتم العثور على نتائج مطابقة تماماً",
        noExactMatchesHint = "تحقق من الإملاء أو ابحث عن العبارة الأصلية أو تصفح النتائج الأوسع ذات الصلة أدناه.",
        exactMatchesHeaderFormat = "النتائج المطابقة (%d)",
        broaderRelatedHeaderFormat = "نتائج أوسع ذات صلة (%d)",
        changePhotoLabel = "تغيير الصورة",
        removePhotoLabel = "إزالة الصورة",
        cropPhotoTitle = "قص صورة الملف الشخصي",
        zoomLabel = "التكبير",
        cropDragHint = "اسحب لضبط الموضع وحرّك للتكبير",
        photoUpdatedMsg = "تم تحديث صورة الملف الشخصي.",
        photoRemovedMsg = "تمت إزالة صورة الملف الشخصي.",
        localAiTitle = "الذكاء الاصطناعي المحلي",
        localModelsTab = "النماذج المحلية",
        localAiPrivacyHint = "محلي 100% — محادثاتك ومحتوى كتبك تبقى خاصة على جهازك.",
        availableStorageFormat = "المساحة المتوفرة: %s",
        deviceRamFormat = "ذاكرة الجهاز: %d م.ب",
        activeModelLabel = "النموذج النشط",
        noModelInstalledHint = "لم يتم تنزيل نموذج محلي بعد. نزّل نموذجاً يدوياً أدناه أو استخدم أدوات الدراسة المحلية.",
        installUseModel = "تفعيل",
        activeChipLabel = "مُفعّل",
        insufficientRamWarning = "الذاكرة العشوائية غير كافية لهذا النموذج",
        insufficientStorageWarning = "مساحة التخزين غير كافية",
        verifyingChecksumLabel = "جاري التحقق من سلامة الملف…",
        mathHelpPromptLabel = "شرح رياضيات",
        codeHelpPromptLabel = "مساعدة برمجة",
        studyQuestionsPromptLabel = "أسئلة وتمارين",
        explainTextPromptLabel = "شرح نص",
        localChatModeLabel = "محادثة محلية",
        bookAdvisorModeLabel = "مستشار الكتب",
        stopGeneratingLabel = "إيقاف",
        clearChatLabel = "مسح المحادثة",
        localThinkingLabel = "النموذج يفكّر…",
        localGeneratingFormat = "جاري التوليد عبر %s…",
        catContinueReading = "متابعة القراءة",
        catRecentlyAdded = "أُضيف حديثاً",
        catFreeBooks = "كتب مجانية",
        catMathematics = "الرياضيات",
        catPsychology = "علم النفس",
        catCsProgramming = "علوم الحاسوب والبرمجة",
        catEngineeringTech = "الهندسة والتكنولوجيا",
        catPhysics = "الفيزياء",
        catLiteratureNovels = "الأدب والروايات",
        catHistory = "التاريخ",
        catPhilosophy = "الفلسفة",
        catLanguages = "اللغات",
        catIslamicStudies = "الدراسات الإسلامية",
        catPopularAcademic = "الكتب الأكاديمية الشائعة",
        catRecommendedBooks = "كتب موصى بها",
        discoverCuratedBooksCta = "تحديث أرفف المكتبة",
        seeAllInDiscover = "ابحث أكثر في اكتشف",
        loadingShelvesHint = "جاري تحميل الكتب تلقائياً…",
        loadingMoreBooks = "جاري تحميل المزيد…",
        updatingLibraryBackground = "جاري تحديث أرفف المكتبة…",
        offlineEmptyShelfHint = "أنت غير متصل بالإنترنت. اتصل لتحميل الكتب أو تصفح مكتبتك المحمّلة.",
        zoomInLabel = "تكبير",
        zoomOutLabel = "تصغير",
        resetZoomFitLabel = "ملاءمة",
        resetTextSizeLabel = "افتراضي",
        textSizeLabel = "حجم النص",
        themeGalleryTitle = "معرض الثيمات",
        themeGallerySubtitle = "%d ثيمات مميزة • معاينة فورية قبل التطبيق",
        openThemeGalleryCta = "تصفح معرض الثيمات (%d ثيم)",
        instantLivePreview = "معاينة حية فورية",
        previewingThemeFormat = "معاينة: %s",
        applyThemeLabel = "تطبيق الثيم",
        cancelPreviewLabel = "إلغاء المعاينة",
        activeThemeBadge = "المُختار",
        customAccentTitle = "لون تمييز مخصص",
        customAccentHexHint = "#RRGGBB (مثال: #7C4DFF)",
        invalidHexWarning = "أدخل رمز لون سداسي صحيح مثل #10B981",
        applyHexLabel = "تطبيق اللون",
        resetCustomAccent = "إزالة اللون المخصص",
        signatureDarkTag = "داكن",
        signatureLightTag = "فاتح",
        themeAppliedMsgFormat = "تم تطبيق ثيم «%s».",
        appThemeDefaultsRestoredMsg = "تمت استعادة ثيم التطبيق الافتراضي مع الحفاظ على إعدادات القارئ.",
        islamicAllSubcategory = "الكل",
        islamicSubQuranTafsir = "القرآن والتفسير",
        islamicSubHadithSunnah = "الحديث والسنة",
        islamicSubFiqh = "الفقه الإسلامي",
        islamicSubHistory = "التاريخ الإسلامي",
        islamicSubAqeedah = "العقيدة",
        islamicSubClassicalHeritage = "التراث العربي الكلاسيكي",
        islamicSubAcademic = "الدراسات الإسلامية الأكاديمية",
        aboutTitle = "حول مكتبة AYNOX",
        openAboutPage = "عرض صفحة التطبيق الكاملة",
        aboutTagline = "مكتبة رقمية متعددة اللغات وقارئ خاص يعمل دون إنترنت",
        aboutDescription = "اكتشف واقرأ كتب الوصول المفتوح والملكية العامة والملفات المحلية بصيغ EPUB وPDF وHTML وTXT مع تقليب ثلاثي الأبعاد ودعم العربية من اليمين إلى اليسار والترجمة المحلية وذكاء اصطناعي يعمل بالكامل على جهازك.",
        aboutVersionBuildFormat = "الإصدار %s (البناء %d)",
        aboutFeaturesTitle = "أبرز المزايا",
        aboutFeatureSourcesTitleFormat = "%d+ مصدر مكتبي موثّق",
        aboutFeatureSourcesDescFormat = "مرتّبة في %d تصنيفاً تشمل العلوم والرياضيات والبرمجة والدراسات الإسلامية والأدب.",
        aboutFeatureReaderTitle = "قارئ متكامل لصيغ EPUB وPDF وHTML وTXT",
        aboutFeatureReaderDesc = "يتضمن تقليب الصفحات ثلاثي الأبعاد ودعم العربية RTL والتظليل والإشارات المرجعية وتخصيص تكبير صفحات PDF.",
        aboutFeatureLocalAiTitle = "ذكاء اصطناعي محلي 100%",
        aboutFeatureLocalAiDesc = "يشغّل نماذج LiteRT-LM وأدوات تلخيص واختبارات الكتب محلياً على جهازك دون إرسال محادثاتك إلى السحابة.",
        aboutFeatureTranslationTitle = "ترجمة محلية دون إنترنت (ML Kit)",
        aboutFeatureTranslationDesc = "ترجمة فورية داخل النص أو ثنائية اللغة بعد تنزيل حزم اللغات لمرة واحدة.",
        aboutFeatureShelvesTitle = "أرفف مخصصة وإحصائيات ومزامنة",
        aboutFeatureShelvesDesc = "نظّم مكتبتك وتابع وقت القراءة، مع مزامنة اختيارية للتقدم والملاحظات عبر حساب Google.",
        aboutLanguagesTitle = "اللغات المدعومة للواجهة والكتب",
        aboutPrivacyTitle = "الذكاء الاصطناعي المحلي وخصوصية البيانات",
        aboutPrivacyBody = "يعمل ذكاء AYNOX الاصطناعي محلياً بالكامل على جهازك؛ حيث تبقى محادثاتك ومقاطع كتبك على الجهاز ولا تُرسل إلى خوادم ذكاء اصطناعي خارجية، مع بقاء المزامنة السحابية اختيارية.",
        aboutStorageTitle = "التخزين المحلي والذاكرة المؤقتة",
        aboutLicensesBtnLabel = "عرض تراخيص المصادر المفتوحة والفهارس",
        aboutDeveloperTitle = "المطور والعلامة التجارية",
        aboutDeveloperRole = "تصميم وتطوير AYNOX",
        pdfZoomCustomizeTitle = "تخصيص تكبير الصور وPDF",
        pdfFitModeLabel = "وضع ملاءمة الصفحة",
        pdfFitPageLabel = "ملاءمة الصفحة",
        pdfFitWidthLabel = "ملاءمة العرض",
        pdfMaxZoomFormat = "الحد الأقصى للتكبير: %.1fx",
        pdfDoubleTapZoomFormat = "تكبير النقر المزدوج: %.1fx",
        pdfRotationFormat = "التدوير: %d°",
        pdfRotateClockwiseLabel = "تدوير 90°",
        pdfResetZoomImagePrefsLabel = "إعادة ضبط إعدادات الصورة",
        pdfZoomCustomizeBtnDesc = "تخصيص التكبير وتدوير الصفحة",
        pdfPanUpDesc = "تحريك لأعلى",
        pdfPanDownDesc = "تحريك لأسفل",
        pdfPanLeftDesc = "تحريك لليسار",
        pdfPanRightDesc = "تحريك لليمين",
        availableBooksCountFormat = "%d كتاب",
        islamicFilterSectionTitle = "تصفية المحتوى الإسلامي",
        islamicFilterPrivacySubtitle = "تُحفظ الإعدادات محلياً على جهازك فقط ولا تُرفع للسحابة أبداً.",
        islamicFilterModeLabel = "وضع التصفية",
        islamicFilterModeShowAll = "عرض الكل",
        islamicFilterModeMarkRestricted = "وسم المحظور",
        islamicFilterModeHideRestricted = "إخفاء المحظور",
        islamicFilterCategoriesTitle = "فئات المحتوى المقيّد",
        restrictedCatAtheismAdvocacy = "الترويج للإلحاد",
        restrictedCatAntiReligiousPropaganda = "الدعاية المعادية للأديان",
        restrictedCatRejectionOfBeliefs = "رفض المعتقدات الدينية",
        customRestrictedTopicsTitle = "مواضيع مقيّدة مخصصة",
        customRestrictedTopicsHint = "أضف كلمة أو موضوعاً…",
        addTopicLabel = "إضافة",
        restrictedBadgeLabel = "ممنوع / Restricted",
        hiddenBooksBannerFormat = "تم إخفاء %d كتاب بواسطة مرشح المحتوى الإسلامي",
        reviewFilteredBooksLabel = "مراجعة الكتب المصفّاة",
        reviewFilteredBooksTitle = "مراجعة الكتب المقيّدة",
        reviewFilteredBooksEmpty = "لا توجد كتب مقيّدة أو مخفية في العرض الحالي.",
        allowThisBookLabel = "السماح بهذا الكتاب",
        bookOverriddenAllowedLabel = "مسموح به (تجاوز يدوي)",
        removeOverrideLabel = "إعادة التصفية",
        clearOverridesLabel = "مسح التجاوزات",
        restoreFilterDefaultsLabel = "استعادة الافتراضي",
        filterDefaultsRestoredMsg = "تمت استعادة الإعدادات الافتراضية لتصفية المحتوى الإسلامي.",
        classificationReasonFormat = "سبب التصنيف: %s",
        matchedCustomTopicFormat = "موضوع مخصص: %s",
        safeDeleteBookTitle = "حذف الكتاب المحمّل؟",
        safeDeleteBookMessageFormat = "هل تريد حذف «%s» من تخزين الجهاز؟ ستبقى جلسات القراءة والإشارات المرجعية والملفات المشتركة بأمان.",
        deleteOfflineBookLabel = "حذف الكتاب",
        classificationNeutralAcademicNote = "دراسة أكاديمية محايدة — يظل متاحاً للقراءة.",
        classificationReligiousRefutationNote = "نقاش أو رد ديني — يظل متاحاً للقراءة.",
        sortingTitle = "الترتيب",
        sortedByFormat = "مرتب حسب %s",
        sortMostRelevant = "الأكثر صلة",
        sortMostLiked = "الأكثر إعجاباً",
        sortMostViewed = "الأكثر مشاهدة",
        sortMostDownloaded = "الأكثر تحميلاً",
        sortHighestRated = "الأعلى تقييماً",
        sortMostCited = "الأكثر استشهاداً",
        sortNewestFirst = "الأحدث أولاً",
        sortMostPopular = "الأكثر شعبية",
        sortTitleAsc = "العنوان أ–ي",
        sortAuthorAsc = "المؤلف أ–ي",
        sortOldestFirst = "الأقدم أولاً",
        popularityStatsLabel = "مؤشرات الشعبية والتفاعل",
        popularityMetricsUnavailable = "مؤشرات الشعبية غير متوفرة من هذا المصدر",
        likesLabel = "إعجاب",
        viewsLabel = "مشاهدة",
        downloadsStatLabel = "تحميل",
        ratingLabel = "التقييم",
        citationsReadsLabel = "الاستشهادات",
        starsLabel = "النجوم",
        readingLogAddsLabel = "إضافات سجل القراءة",
        wantToReadAddsLabel = "إضافات أريد قراءته",
        editionsLabel = "الطبعات",
      ),
  )

val FrenchStrings =
  AynoxStrings(
    appName = "AYNOX-Library",
    tabHome = "Accueil",
    tabExplore = "Découvrir",
    tabLibrary = "Bibliothèque",
    tabDownloads = "Téléchargements",
    tabSettings = "Profil",
    greetingMorning = "Bonjour",
    greetingAfternoon = "Bon après-midi",
    greetingEvening = "Bonsoir",
    continueReading = "Reprendre la lecture",
    recommendedForYou = "Recommandé pour vous",
    popularBooks = "Livres populaires",
    freeLibrary = "Bibliothèque gratuite",
    premiumLibrary = "Bibliothèque Premium",
    recentlyAdded = "Récemment ajoutés",
    categories = "Parcourir les catégories",
    viewAll = "Tout voir",
    searchHint = "Titre, auteur, ISBN, éditeur ou sujet…",
    searchPremiumHint = "Rechercher des livres commerciaux, auteurs, ISBN…",
    exploreAll = "Toutes sources",
    exploreFree = "Sources gratuites",
    explorePremium = "Offres Premium",
    offlineBanner = "Mode hors ligne — Résultats en cache et livres téléchargés",
    retry = "Réessayer",
    cancel = "Annuler",
    save = "Enregistrer",
    delete = "Supprimer",
    close = "Fermer",
    create = "Créer",
    rename = "Renommer",
    download = "Télécharger",
    readOffline = "Lire hors ligne",
    openOffline = "Ouvrir hors ligne",
    bookDetails = "Détails du livre",
    myLibraryTitle = "Ma Bibliothèque",
    favorites = "Favoris",
    downloaded = "Téléchargés",
    imported = "Importés",
    history = "Historique",
    collections = "Collections",
    newCollection = "Nouvelle étagère",
    importBook = "Importer un livre",
    downloadsTitle = "Gestionnaire de téléchargements",
    noDownloadsTitle = "Aucun téléchargement actif",
    noDownloadsHint = "Les livres téléchargés depuis Découvrir apparaissent ici avec progression, pause/reprise et réessai.",
    pause = "Pause",
    resume = "Reprendre",
    settingsTitle = "Profil et Paramètres",
    appearanceSection = "Apparence",
    themeSystem = "Système",
    themeLight = "Clair",
    themeDark = "Sombre",
    accentColor = "Couleur d'accent",
    languageSection = "Langue de l'interface",
    readingPrefsSection = "Préférences de lecture",
    storageSection = "Stockage et Cache",
    clearCache = "Vider le cache de recherche",
    privacySection = "Confidentialité et Annotations",
    clearSearchHistory = "Effacer l'historique",
    exportAnnotations = "Exporter notes et surlignages (JSON)",
    aboutSection = "À propos d'AYNOX-Library",
    online = "En ligne",
    offline = "Hors ligne",
    emptyLibraryTitle = "Votre bibliothèque est vide",
    emptyLibraryHint = "Téléchargez des livres depuis Découvrir, ajoutez des favoris ou importez vos fichiers EPUB et PDF.",
    addToCollection = "Ajouter à l'étagère",
    shareBook = "Partager le livre",
    officialStore = "Boutique officielle",
    webPreview = "Aperçu Web",
    noInternetCachedError = "Vous êtes hors ligne et aucun résultat en cache n'est disponible.",
    filtersTitle = "Filtres",
    resetAll = "Tout réinitialiser",
    applyFilters = "Appliquer les filtres",
    aiAssistantTitle = "AYNOX AI",
    askAiHint = "Question sur ce livre, suggestions ou programme…",
    dashboardTitle = "Statistiques de lecture",
    readingQueue = "À lire",
    compareEditions = "Comparer les éditions",
    similarBooks = "Livres similaires",
    duplicateManager = "Gestion des doublons",
    resetPersonalization = "Réinitialiser la personnalisation",
    cacheExpiration = "Expiration du cache",
    summarizeChapter = "Résumé IA du chapitre",
    pagedView = "Vue paginée",
    scrollingView = "Défilement continu",
    tabAi = "AYNOX AI",
    askYourBook = "Livre RAG",
    studyStudio = "Étude IA",
    aiDiscovery = "Découverte",
    summaries = "Résumés",
    quizzes = "Quiz",
    flashcards = "Cartes",
    offlineLanguagesTitle = "Langues hors ligne",
    offlineTranslationSubtitle = "Packs de traduction ML Kit locaux",
    cloudSyncTitle = "Synchronisation Cloud",
    signInGoogle = "Connexion Google",
    signOut = "Déconnexion",
    syncNow = "Synchroniser",
    ctxTranslate = "Traduire",
    ctxExplain = "Expliquer",
    ctxDefine = "Définir",
    ctxCopy = "Copier",
    ctxHighlight = "Surligner",
    ctxAskAi = "Demander à l'IA",
    myShelves = "Mes étagères",
    editShelf = "Modifier l'étagère",
    shelfColor = "Couleur",
    shelfCover = "Couverture",
    chooseFromGallery = "Galerie",
    quickTemplates = "Modèles rapides",
    booksCountSuffix = "livres",
    dragToReorderHint = "Maintenez et glissez ou utilisez les flèches",
    allBooksSection = "Tous les livres",
    personalizationTitle = "Apparence et personnalisation",
    appWallpaper = "Fond d'écran",
    appFontLabel = "Police de l'interface",
    readerFontLabel = "Police de lecture",
    fontSizeLabel = "Taille du texte",
    lineSpacingLabel = "Interligne",
    marginsLabel = "Marges",
    readerBgLabel = "Fond du lecteur",
    readerTextColorLabel = "Couleur du texte",
    livePreviewLabel = "Aperçu en direct",
    saveChangesLabel = "Enregistrer",
    restoreDefaultsLabel = "Réinitialiser",
    currentlyReadingLabel = "Lecture en cours",
    quickStatsLabel = "Statistiques rapides",
    booksCompletedLabel = "Terminés",
    hoursReadLabel = "Heures lues",
    pagesReadLabel = "Pages",
    streakDaysLabel = "Jours consécutifs",
    customizeBtnLabel = "Personnaliser",
    readingNow = "Lectures en cours",
    readNow = "Lire",
    downloadAndRead = "Télécharger et lire",
    removeFromReadingNow = "Retirer des lectures",
    manageSources = "Gérer les sources",
    positionPageFormat = "Page %d / %d",
    positionChapterFormat = "Ch %d / %d",
    searchAllLibraries = "Toutes les bibliothèques",
    cancelSearch = "Annuler la recherche",
    discoverReadyTitle = "Prêt à explorer les bibliothèques",
    discoverReadyHint = "Saisissez un titre, auteur ou sujet pour interroger 5 à 8 sources pertinentes, ou activez Toutes les bibliothèques.",
    enableAllSources = "Tout activer",
    disableAllSources = "Tout désactiver",
    browseLibraryCategories = "Catégories de bibliothèques",
    sourcesCountFormat = "%d sources",
    featuredSourcesLabel = "Bibliothèques vedettes",
    allSourcesInCategory = "Sources incluses",
    browseFeaturedCategoryBooks = "Explorer les livres phares",
    searchWithinCategoryHint = "Rechercher dans %s…",
    backToCategories = "Toutes les catégories",
    accessPublicDomain = "Domaine public",
    accessOpenAccess = "Libre accès",
    accessFree = "Gratuit",
    accessRestricted = "Restreint",
    statusFunctional = "Complet",
    statusSearchOnly = "Métadonnées / Web",
    statusRestricted = "Authentification requise",
    statusUnavailable = "Indisponible",
    presetsLabel = "Préréglages rapides",
    presetMath = "Mathématiques",
    presetProgramming = "Programmation",
    presetArabic = "Arabe",
    presetFrench = "Français",
    presetEnglish = "Anglais",
    presetAcademic = "Académique",
    onlineOnly = "En ligne uniquement",
    availableOnline = "Disponible en ligne",
    availableOffline = "Disponible hors ligne",
    offlineReady = "Prêt hors ligne",
    downloadableLabel = "Téléchargeable",
    providerRestrictedLabel = "Restreint par la source",
    freeLabel = "Gratuit",
    premiumLabel = "Premium",
    cachedStatusTag = "En cache",
    openOfficialSource = "Ouvrir la source officielle",
    printBook = "Imprimer le livre",
    savePrintablePdf = "Exporter PDF imprimable",
    printingPreparing = "Préparation de l'impression…",
    printServiceUnavailable = "Le service d'impression système est indisponible. Vous pouvez enregistrer un PDF imprimable.",
    printDrmBlocked = "L'impression est désactivée par les restrictions de l'éditeur ou DRM.",
    extra =
      AynoxExtraStrings(
        sourceFormat = "Source : %s",
        alsoIndexedOnFormat = "Également indexé sur : %s",
        tabOverview = "Aperçu",
        tabSummary = "Résumé",
        tabAbout = "À propos",
        readMatchScoreLabel = "Votre score de compatibilité",
        downloadPausedFormat = "Téléchargement en pause (%d Ko enregistrés). Gérez-le dans l'onglet Téléchargements.",
        availableOfflineFormats = "Formats disponibles hors ligne",
        drmNoticeText = "Cette édition commerciale ou de prêt utilise un DRM éditeur ou un achat en boutique. Utilisez le bouton officiel ci-dessous.",
        moreByAuthorFormat = "Plus par %s",
        inToReadQueue = "Dans la file À lire",
        addToQueue = "Ajouter à la file",
        viewComparison = "Voir la comparaison",
        noSynopsisFormat = "Aucun résumé fourni par %s.",
        subjectsLabel = "Sujets",
        metaProvider = "Fournisseur",
        metaAvailability = "Disponibilité",
        metaLanguage = "Langue",
        metaPublisher = "Éditeur",
        metaPublished = "Publié",
        metaPages = "Pages",
        metaLicense = "Licence",
        metaFileSize = "Taille du fichier",
        metaPrice = "Prix",
        metaAlsoOn = "Également sur",
        createCollectionHint = "Créez une collection ci-dessous pour organiser ce livre.",
        localReaderProfile = "Profil lecteur local AYNOX",
        editLabel = "Modifier",
        pendingOpsFormat = "%d en file",
        lastSyncedFormat = "Dernière synchro : %s • %d fiches fusionnées",
        googleSyncBenefit = "Connectez-vous avec Google pour synchroniser votre progression, surlignages, signets, résumés IA, quiz et cartes entre appareils.",
        autoCloudSync = "Synchronisation auto",
        offlineSyncQueueHint = "Hors ligne : les modifications sont mises en file locale et synchronisées dès reconnexion.",
        translationPackSummaryFormat = "%s • %d packs installés (~%d Mo) • Cible : %s",
        cachedTranslationsFormat = "Traductions en cache : %d éléments (%s)",
        defaultTranslationDisplay = "Affichage par défaut de la traduction",
        clearShortCache = "Vider le cache",
        defaultFontLabel = "Police par défaut",
        defaultBackgroundLabel = "Arrière-plan par défaut",
        defaultPageTurnLabel = "Animation de page par défaut",
        defaultReadingDirectionLabel = "Sens de lecture par défaut",
        storageBreakdownFormat = "Livres : %s • Couvertures : %s • Cache temp. : %s",
        appVersionLine = "AYNOX-Library • Version 1.0.0",
        developerBrandLine = "Développeur et marque : AYNOX",
        licensesLabel = "Licences",
        profileNameLabel = "Nom du profil",
        displayNameLabel = "Nom d'affichage",
        confirmClearSearchHistoryMsg = "Supprimer tous les termes de recherche récents enregistrés sur cet appareil ?",
        confirmResetPersonalizationMsg = "Effacer les recommandations ignorées, l'historique des sessions et les catégories préférées ? Vos livres et notes restent conservés.",
        openSourceAttributionsTitle = "Licences open source et fournisseurs",
        coverImageContentDescFormat = "Couverture de %s",
        drmProtectedDesc = "DRM ou accès boutique",
        removeFromQueueDesc = "Retirer de À lire",
        addToQueueDesc = "Ajouter à À lire",
        removeFromCompareDesc = "Retirer de la comparaison",
        compareEditionDesc = "Comparer l'édition",
        queuedStatusLabel = "En file…",
        infoBtnLabel = "Infos",
        authRequiredShort = "Auth",
        didYouMeanFormat = "Vouliez-vous dire : %s ?",
        showingResultsForFormat = "Résultats pour « %s »",
        searchInsteadForFormat = "Rechercher plutôt « %s »",
        noExactMatchesTitle = "Aucune correspondance exacte trouvée",
        noExactMatchesHint = "Vérifiez l'orthographe, recherchez le terme d'origine ou consultez les résultats associés élargis ci-dessous.",
        exactMatchesHeaderFormat = "Correspondances exactes (%d)",
        broaderRelatedHeaderFormat = "Résultats associés élargis (%d)",
        changePhotoLabel = "Changer la photo",
        removePhotoLabel = "Supprimer la photo",
        cropPhotoTitle = "Recadrer la photo",
        zoomLabel = "Zoom",
        cropDragHint = "Glissez pour ajuster, zoomez",
        photoUpdatedMsg = "Photo de profil mise à jour.",
        photoRemovedMsg = "Photo de profil supprimée.",
        localAiTitle = "IA locale sur l'appareil",
        localModelsTab = "Modèles locaux",
        localAiPrivacyHint = "100% local — Vos échanges et livres restent privés sur l'appareil.",
        availableStorageFormat = "Stockage disponible : %s",
        deviceRamFormat = "RAM de l'appareil : %d Mo",
        activeModelLabel = "Modèle actif",
        noModelInstalledHint = "Aucun modèle local téléchargé. Téléchargez-en un manuellement ci-dessous ou utilisez l'aide hors ligne intégrée.",
        installUseModel = "Activer",
        activeChipLabel = "Actif",
        insufficientRamWarning = "RAM insuffisante pour ce modèle",
        insufficientStorageWarning = "Espace de stockage insuffisant",
        verifyingChecksumLabel = "Vérification de l'intégrité…",
        mathHelpPromptLabel = "Aide Maths",
        codeHelpPromptLabel = "Programmation",
        studyQuestionsPromptLabel = "Exercices",
        explainTextPromptLabel = "Expliquer texte",
        localChatModeLabel = "Discussion locale",
        bookAdvisorModeLabel = "Conseiller livres",
        stopGeneratingLabel = "Arrêter",
        clearChatLabel = "Effacer",
        localThinkingLabel = "Le modèle réfléchit…",
        localGeneratingFormat = "Génération avec %s…",
        catContinueReading = "Reprendre la lecture",
        catRecentlyAdded = "Récemment ajoutés",
        catFreeBooks = "Livres gratuits",
        catMathematics = "Mathématiques",
        catPsychology = "Psychologie",
        catCsProgramming = "Informatique & Programmation",
        catEngineeringTech = "Ingénierie & Technologie",
        catPhysics = "Physique",
        catLiteratureNovels = "Littérature & Romans",
        catHistory = "Histoire",
        catPhilosophy = "Philosophie",
        catLanguages = "Langues",
        catIslamicStudies = "Études islamiques",
        catPopularAcademic = "Livres académiques populaires",
        catRecommendedBooks = "Livres recommandés",
        discoverCuratedBooksCta = "Actualiser les rayons",
        seeAllInDiscover = "Explorer plus dans Découvrir",
        loadingShelvesHint = "Chargement automatique des livres…",
        loadingMoreBooks = "Chargement de plus de livres…",
        updatingLibraryBackground = "Mise à jour des rayons…",
        offlineEmptyShelfHint = "Vous êtes hors ligne. Connectez-vous pour charger cette catégorie ou lisez vos livres hors ligne.",
        zoomInLabel = "Zoom avant",
        zoomOutLabel = "Zoom arrière",
        resetZoomFitLabel = "Ajuster",
        resetTextSizeLabel = "Réinit.",
        textSizeLabel = "Taille texte",
        themeGalleryTitle = "Galerie des Thèmes",
        themeGallerySubtitle = "%d thèmes exclusifs • Aperçu instantané avant d'appliquer",
        openThemeGalleryCta = "Explorer la Galerie (%d thèmes)",
        instantLivePreview = "Aperçu en direct",
        previewingThemeFormat = "Aperçu : %s",
        applyThemeLabel = "Appliquer",
        cancelPreviewLabel = "Annuler l'aperçu",
        activeThemeBadge = "Sélectionné",
        customAccentTitle = "Couleur d'accent personnalisée",
        customAccentHexHint = "#RRGGBB (ex. #7C4DFF)",
        invalidHexWarning = "Entrez un code hexadécimal valide (#10B981)",
        applyHexLabel = "Appliquer Hex",
        resetCustomAccent = "Réinit. accent",
        signatureDarkTag = "Sombre",
        signatureLightTag = "Clair",
        themeAppliedMsgFormat = "Thème « %s » appliqué.",
        appThemeDefaultsRestoredMsg = "Thème de l'application restauré. Paramètres de lecture conservés.",
        islamicAllSubcategory = "Tout",
        islamicSubQuranTafsir = "Coran & Tafsir",
        islamicSubHadithSunnah = "Hadith & Sunna",
        islamicSubFiqh = "Jurisprudence (Fiqh)",
        islamicSubHistory = "Histoire islamique",
        islamicSubAqeedah = "Aqida",
        islamicSubClassicalHeritage = "Patrimoine arabe classique",
        islamicSubAcademic = "Études académiques islamiques",
        aboutTitle = "À propos d'AYNOX-Library",
        openAboutPage = "Présentation du produit",
        aboutTagline = "Bibliothèque numérique multilingue et liseuse privée hors ligne",
        aboutDescription = "Découvrez et lisez des livres libres d'accès et locaux en EPUB, PDF, HTML et TXT avec effet de page 3D, support arabe RTL, traduction ML Kit hors ligne et IA 100 % locale.",
        aboutVersionBuildFormat = "Version %s (Build %d)",
        aboutFeaturesTitle = "Fonctionnalités clés",
        aboutFeatureSourcesTitleFormat = "Plus de %d sources vérifiées",
        aboutFeatureSourcesDescFormat = "Classées en %d catégories couvrant sciences, mathématiques, programmation et littérature.",
        aboutFeatureReaderTitle = "Lecteur EPUB, PDF, HTML et TXT",
        aboutFeatureReaderDesc = "Inclut page tournée 3D, mise en page arabe RTL, surlignage, signets et zoom image personnalisé.",
        aboutFeatureLocalAiTitle = "IA AYNOX 100 % locale",
        aboutFeatureLocalAiDesc = "Exécute les modèles LiteRT-LM et les outils RAG localement sur votre appareil sans aucun envoi vers le cloud.",
        aboutFeatureTranslationTitle = "Traduction hors ligne ML Kit",
        aboutFeatureTranslationDesc = "Traduction instantanée intégrée, bilingue ou superposée avec packs hors ligne.",
        aboutFeatureShelvesTitle = "Étagères, statistiques et synchro",
        aboutFeatureShelvesDesc = "Organisez vos collections, suivez votre lecture et synchronisez vos notes avec Google.",
        aboutLanguagesTitle = "Langues prises en charge",
        aboutPrivacyTitle = "IA locale et confidentialité",
        aboutPrivacyBody = "L'IA AYNOX fonctionne entièrement sur votre appareil. Vos discussions et extraits restent en local sans envoi vers des API IA cloud. La synchronisation cloud reste facultative.",
        aboutStorageTitle = "Stockage hors ligne et cache",
        aboutLicensesBtnLabel = "Voir les licences et sources",
        aboutDeveloperTitle = "Développeur et marque",
        aboutDeveloperRole = "Conçu et développé par AYNOX",
        pdfZoomCustomizeTitle = "Personnalisation du zoom image",
        pdfFitModeLabel = "Mode d'ajustement",
        pdfFitPageLabel = "Page entière",
        pdfFitWidthLabel = "Largeur",
        pdfMaxZoomFormat = "Zoom max : %.1fx",
        pdfDoubleTapZoomFormat = "Double-tap : %.1fx",
        pdfRotationFormat = "Rotation : %d°",
        pdfRotateClockwiseLabel = "Pivoter 90°",
        pdfResetZoomImagePrefsLabel = "Réinitialiser l'image",
        pdfZoomCustomizeBtnDesc = "Personnaliser le zoom et la rotation",
        pdfPanUpDesc = "Déplacer vers le haut",
        pdfPanDownDesc = "Déplacer vers le bas",
        pdfPanLeftDesc = "Déplacer vers la gauche",
        pdfPanRightDesc = "Déplacer vers la droite",
        availableBooksCountFormat = "%d livres",
        islamicFilterSectionTitle = "Filtre de contenu islamique",
        islamicFilterPrivacySubtitle = "Stocké uniquement sur votre appareil. Jamais synchronisé dans le cloud.",
        islamicFilterModeLabel = "Mode de filtrage",
        islamicFilterModeShowAll = "Tout afficher",
        islamicFilterModeMarkRestricted = "Marquer restreints",
        islamicFilterModeHideRestricted = "Masquer restreints",
        islamicFilterCategoriesTitle = "Catégories de contenu restreint",
        restrictedCatAtheismAdvocacy = "Promotion de l'athéisme",
        restrictedCatAntiReligiousPropaganda = "Propagande antireligieuse",
        restrictedCatRejectionOfBeliefs = "Rejet des croyances religieuses",
        customRestrictedTopicsTitle = "Sujets restreints personnalisés",
        customRestrictedTopicsHint = "Ajouter un mot-clé ou sujet…",
        addTopicLabel = "Ajouter",
        restrictedBadgeLabel = "Restreint / ممنوع",
        hiddenBooksBannerFormat = "%d livre(s) masqué(s) par le filtre islamique",
        reviewFilteredBooksLabel = "Examiner les livres filtrés",
        reviewFilteredBooksTitle = "Révision des livres filtrés",
        reviewFilteredBooksEmpty = "Aucun livre signalé ou masqué dans cette vue.",
        allowThisBookLabel = "Autoriser ce livre",
        bookOverriddenAllowedLabel = "Autorisé (Exception)",
        removeOverrideLabel = "Réappliquer le filtre",
        clearOverridesLabel = "Effacer les exceptions",
        restoreFilterDefaultsLabel = "Rétablir par défaut",
        filterDefaultsRestoredMsg = "Paramètres par défaut du filtre islamique rétablis.",
        classificationReasonFormat = "Signalé pour : %s",
        matchedCustomTopicFormat = "Sujet personnalisé : %s",
        safeDeleteBookTitle = "Supprimer le livre hors ligne ?",
        safeDeleteBookMessageFormat = "Supprimer « %s » du stockage ? Vos sessions de lecture, signets et fichiers partagés sont préservés.",
        deleteOfflineBookLabel = "Supprimer le livre",
        classificationNeutralAcademicNote = "Recherche académique neutre — conservé accessible.",
        classificationReligiousRefutationNote = "Discussion ou réfutation religieuse — conservé accessible.",
        sortingTitle = "Tri",
        sortedByFormat = "Trié par %s",
        sortMostRelevant = "Plus pertinents",
        sortMostLiked = "Plus aimés",
        sortMostViewed = "Plus vus",
        sortMostDownloaded = "Plus téléchargés",
        sortHighestRated = "Mieux notés",
        sortMostCited = "Plus cités",
        sortNewestFirst = "Plus récents",
        sortMostPopular = "Plus populaires",
        sortTitleAsc = "Titre A–Z",
        sortAuthorAsc = "Auteur A–Z",
        sortOldestFirst = "Plus anciens",
        popularityStatsLabel = "Indicateurs de popularité",
        popularityMetricsUnavailable = "Statistiques de popularité indisponibles pour cette source",
        likesLabel = "J'aime",
        viewsLabel = "Vues",
        downloadsStatLabel = "Téléchargements",
        ratingLabel = "Note",
        citationsReadsLabel = "Citations",
        starsLabel = "Étoiles",
        readingLogAddsLabel = "Ajouts au journal de lecture",
        wantToReadAddsLabel = "Ajouts « À lire »",
        editionsLabel = "Éditions",
      ),
  )

fun stringsForLanguage(language: AppLanguage): AynoxStrings =
  when (language) {
    AppLanguage.ARABIC -> ArabicStrings
    AppLanguage.FRENCH -> FrenchStrings
    AppLanguage.ENGLISH -> EnglishStrings
  }

val LocalAynoxStrings = staticCompositionLocalOf { EnglishStrings }
