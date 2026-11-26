package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.core.model.BookDownloadOption
import com.example.core.model.BookItem
import com.example.core.model.LanguageFilter
import com.example.core.model.PriceFilter
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderStatus
import com.example.core.model.ProviderTier
import com.example.core.model.SearchField
import com.example.core.model.SearchQuery
import com.example.core.model.SortOption
import com.example.data.local.OpdsServerConfig
import com.example.data.provider.ExternalPlatformNotice
import com.example.data.provider.ThirdPartyEcosystemNotices
import com.example.data.repository.DownloadTaskInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PremiumUiState(
  val queryText: String = "",
  val languageFilter: LanguageFilter = LanguageFilter.ALL,
  val selectedProviderId: String? = null,
  val priceFilter: PriceFilter = PriceFilter.ALL,
  val isLoading: Boolean = false,
  val books: List<BookItem> = emptyList(),
  val providerStatuses: List<ProviderStatus> = emptyList(),
  val fromCache: Boolean = false,
  val showOpdsDialog: Boolean = false,
  val statusBanner: String? = null,
)

class PremiumViewModel(
  private val container: AppContainer,
) : ViewModel() {

  private val searchRepo = container.searchRepository
  private val downloadRepo = container.downloadRepository
  private val prefs = container.preferencesStore

  private val _uiState = MutableStateFlow(PremiumUiState())
  val uiState: StateFlow<PremiumUiState> = _uiState.asStateFlow()

  val opdsConfig: StateFlow<OpdsServerConfig> =
    prefs.opdsConfig.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), OpdsServerConfig())

  val isOnline: StateFlow<Boolean> = container.connectivityObserver.isOnline
  val downloadTasks: StateFlow<Map<String, DownloadTaskInfo>> = downloadRepo.tasks

  val downloadedIds: StateFlow<Set<String>> =
    downloadRepo.downloadedBooks
      .map { list -> list.map { it.bookId }.toSet() }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

  val premiumProviders: List<ProviderDescriptor> = searchRepo.getProviders(ProviderTier.PREMIUM)
  val ecosystemNotices: List<ExternalPlatformNotice> = ThirdPartyEcosystemNotices.notices

  private var searchJob: Job? = null
  private var hasTriggeredInitialLoad = false

  fun ensureLoaded() {
    if (!hasTriggeredInitialLoad && _uiState.value.books.isEmpty()) {
      hasTriggeredInitialLoad = true
      searchPremium("architecture design")
    }
  }

  fun onQueryChange(text: String) {
    _uiState.update { it.copy(queryText = text) }
  }

  fun selectProvider(providerId: String?) {
    _uiState.update { it.copy(selectedProviderId = providerId) }
    searchPremium()
  }

  fun setLanguage(lang: LanguageFilter) {
    _uiState.update { it.copy(languageFilter = lang) }
    searchPremium()
  }

  fun setPriceFilter(priceFilter: PriceFilter) {
    _uiState.update { it.copy(priceFilter = priceFilter) }
    searchPremium()
  }

  fun searchPremium(overrideQuery: String? = null) {
    hasTriggeredInitialLoad = true
    searchJob?.cancel()
    searchJob =
      viewModelScope.launch(Dispatchers.Default) {
        val snapshot = _uiState.value
        val term = (overrideQuery ?: snapshot.queryText).trim().ifBlank { "bestsellers" }
        _uiState.update { it.copy(isLoading = true, statusBanner = null) }

        val query =
          SearchQuery(
            query = term,
            field = SearchField.ALL,
            language = snapshot.languageFilter,
            providerIds = snapshot.selectedProviderId?.let { setOf(it) } ?: emptySet(),
            priceFilter = snapshot.priceFilter,
            sortOption = SortOption.RELEVANCE,
            page = 1,
            tierScope = ProviderTier.PREMIUM,
          )
        val response = searchRepo.search(query, isOnline = isOnline.value, forceRefresh = true)
        container.rememberBooks(response.books)

        _uiState.update {
          it.copy(
            isLoading = false,
            books = response.books,
            providerStatuses = response.providerStatuses,
            fromCache = response.fromCache,
          )
        }
      }
  }

  fun openOpdsDialog() = _uiState.update { it.copy(showOpdsDialog = true) }
  fun closeOpdsDialog() = _uiState.update { it.copy(showOpdsDialog = false) }

  fun saveOpdsConfig(config: OpdsServerConfig) {
    viewModelScope.launch {
      prefs.saveOpdsConfig(config)
      _uiState.update {
        it.copy(
          showOpdsDialog = false,
          statusBanner = if (config.isEnabled) "OPDS server '${config.serverName}' saved." else "Custom OPDS disabled.",
        )
      }
      if (config.isEnabled) {
        searchPremium()
      }
    }
  }

  fun startDownload(book: BookItem, option: BookDownloadOption) {
    container.rememberBook(book)
    downloadRepo.startDownload(book, option)
  }

  fun rememberBook(book: BookItem) = container.rememberBook(book)

  class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      PremiumViewModel(container) as T
  }
}
