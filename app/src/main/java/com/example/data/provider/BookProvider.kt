package com.example.data.provider

import com.example.core.model.BookDownloadOption
import com.example.core.model.BookItem
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderSearchResult
import com.example.core.model.ProviderTier
import com.example.core.model.SearchQuery

interface BookProvider {
  val descriptor: ProviderDescriptor

  suspend fun search(query: SearchQuery): ProviderSearchResult

  /**
   * Resolves a direct download URL if a provider needs a secondary metadata lookup
   * (for example, Internet Archive resolving exact .epub/.pdf filenames).
   */
  suspend fun resolveDownloadOption(
    book: BookItem,
    option: BookDownloadOption,
  ): BookDownloadOption = option
}

data class ExternalPlatformNotice(
  val id: String,
  val name: String,
  val languages: String,
  val statusLabel: String,
  val explanation: String,
  val officialUrl: String,
)

object ThirdPartyEcosystemNotices {
  val notices =
    listOf(
      ExternalPlatformNotice(
        id = "kindle",
        name = "Amazon Kindle Store",
        languages = "Arabic, English, French, Global",
        statusLabel = "No Public API / DRM Restricted",
        explanation =
          "Amazon does not provide an open public Kindle catalog/book-download API for third-party readers and enforces Kindle DRM.",
        officialUrl = "https://www.amazon.com/kindle-dbs/storefront",
      ),
      ExternalPlatformNotice(
        id = "storytel",
        name = "Storytel",
        languages = "Arabic, English, European",
        statusLabel = "Partner-Only / No Public API",
        explanation =
          "Storytel requires private commercial partner agreements and protected subscription playback; no public consumer API is available.",
        officialUrl = "https://www.storytel.com",
      ),
      ExternalPlatformNotice(
        id = "abjjad",
        name = "Abjjad (أبجد)",
        languages = "Arabic",
        statusLabel = "Closed Subscription Platform",
        explanation =
          "Abjjad does not expose a public REST/OPDS API for external book search or offline file export.",
        officialUrl = "https://www.abjjad.com",
      ),
      ExternalPlatformNotice(
        id = "everand",
        name = "Everand / Scribd",
        languages = "English, French, Spanish, Global",
        statusLabel = "No Public Ebook API",
        explanation =
          "Everand subscription ebooks are proprietary and lack an open third-party reader API.",
        officialUrl = "https://www.everand.com",
      ),
    )

  fun hasTierMatch(tier: ProviderTier, scope: ProviderTier?): Boolean =
    scope == null || scope == tier
}
