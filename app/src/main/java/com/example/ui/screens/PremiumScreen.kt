package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.model.BookIdentityHelper
import com.example.core.model.BookItem
import com.example.core.model.LanguageFilter
import com.example.core.model.PriceFilter
import com.example.data.local.OpdsServerConfig
import com.example.ui.components.BookCatalogCard
import com.example.ui.components.ProviderStatusStrip
import com.example.ui.viewmodel.PremiumViewModel

@Composable
fun PremiumScreen(
  viewModel: PremiumViewModel,
  onBookSelected: (BookItem) -> Unit,
  onOpenReader: (String) -> Unit,
  onOpenExternalUrl: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val opdsConfig by viewModel.opdsConfig.collectAsStateWithLifecycle()
  val downloadTasks by viewModel.downloadTasks.collectAsStateWithLifecycle()
  val downloadedIds by viewModel.downloadedIds.collectAsStateWithLifecycle()
  val keyboard = LocalSoftwareKeyboardController.current
  val safeBooks = remember(uiState.books) { BookIdentityHelper.stabilizeBookList(uiState.books, mergeSameItems = true) }
  val safeNotices = remember(viewModel.ecosystemNotices) { viewModel.ecosystemNotices.distinctBy { it.id } }

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    Column(modifier = Modifier.fillMaxSize().widthIn(max = 840.dp)) {
      OutlinedTextField(
        value = uiState.queryText,
        onValueChange = viewModel::onQueryChange,
        placeholder = { Text("Search commercial ebooks, authors, ISBN…") },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = {
          TextButton(
            onClick = {
              keyboard?.hide()
              viewModel.searchPremium()
            },
          ) {
            Text("Search")
          }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions =
          KeyboardActions(
            onSearch = {
              keyboard?.hide()
              viewModel.searchPremium()
            },
          ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).testTag("premium_search_input"),
      )

      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        // Premium Header Banner
        item {
          Box(
            modifier =
              Modifier
                .fillMaxWidth()
                .height(136.dp)
                .clip(RoundedCornerShape(22.dp)),
          ) {
            Image(
              painter = painterResource(id = R.drawable.img_premium_banner),
              contentDescription = stringResource(R.string.cd_premium_banner),
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )
            Box(
              modifier =
                Modifier
                  .fillMaxSize()
                  .background(
                    Brush.verticalGradient(
                      listOf(Color(0x550E1412), Color(0xE00E1412)),
                    ),
                  )
                  .padding(16.dp),
            ) {
              Column(modifier = Modifier.align(Alignment.BottomStart)) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Icon(
                    Icons.Filled.WorkspacePremium,
                    contentDescription = null,
                    tint = Color(0xFFE6B664),
                  )
                  Text(
                    text = "AYNOX Premium Sources",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color(0xFFFFF3DC),
                  )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                  text = "Commercial storefronts, retail pricing, and authenticated OPDS catalogs",
                  style = MaterialTheme.typography.bodySmall,
                  color = Color(0xFFD9CDB8),
                )
              }
            }
          }
        }

        // Active Premium Servers Directory
        item {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              text = "Integrated Premium Servers",
              style = MaterialTheme.typography.titleMedium,
            )
            viewModel.premiumProviders.forEach { provider ->
              val isOpds = provider.id == "opds_premium"
              Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.padding(12.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  Icon(
                    Icons.Filled.WorkspacePremium,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                  )
                  Column(modifier = Modifier.weight(1f)) {
                    Text(provider.name, style = MaterialTheme.typography.titleSmall)
                    Text(
                      provider.tagline,
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                      text =
                        "Languages: ${provider.supportedLanguages.joinToString(", ").uppercase()} • ${provider.authNote}",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.primary,
                    )
                  }
                  if (isOpds) {
                    OutlinedButton(
                      onClick = viewModel::openOpdsDialog,
                      modifier = Modifier.minimumInteractiveComponentSize().testTag("configure_opds_button"),
                    ) {
                      Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                      Spacer(Modifier.width(4.dp))
                      Text(if (opdsConfig.isEnabled) "Edit" else "Connect")
                    }
                  }
                }
              }
            }
          }
        }

        uiState.statusBanner?.let { banner ->
          item {
            Surface(
              color = MaterialTheme.colorScheme.secondaryContainer,
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = banner,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(12.dp),
              )
            }
          }
        }

        // Filter Chips inside Premium
        item {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {

          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            FilterChip(
              selected = uiState.selectedProviderId == null,
              onClick = { viewModel.selectProvider(null) },
              label = { Text("All Premium") },
            )
            viewModel.premiumProviders.forEach { p ->
              FilterChip(
                selected = uiState.selectedProviderId == p.id,
                onClick = { viewModel.selectProvider(p.id) },
                label = { Text(p.name) },
              )
            }
          }

          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            PriceFilter.entries.forEach { pf ->
              FilterChip(
                selected = uiState.priceFilter == pf,
                onClick = { viewModel.setPriceFilter(pf) },
                label = { Text(pf.label) },
              )
            }
            LanguageFilter.entries.take(4).forEach { lang ->
              FilterChip(
                selected = uiState.languageFilter == lang,
                onClick = { viewModel.setLanguage(lang) },
                label = { Text(lang.label) },
              )
            }
          }
        }
      }

      if (uiState.providerStatuses.isNotEmpty()) {
        item {
          ProviderStatusStrip(
            statuses = uiState.providerStatuses,
            onRetryAll = { viewModel.searchPremium() },
          )
        }
      }

      if (uiState.isLoading) {
        item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
      }

      items(safeBooks, key = { it.id }) { book ->
        BookCatalogCard(
          book = book,
          isDownloaded = book.id in downloadedIds,
          downloadTask = downloadTasks[book.id],
          onOpenDetails = {
            viewModel.rememberBook(book)
            onBookSelected(book)
          },
          onDownload = { opt -> viewModel.startDownload(book, opt) },
          onCancelDownload = {},
          onRetryDownload = {},
          onOpenOfflineReader = { onOpenReader(book.id) },
          onOpenExternalStore = onOpenExternalUrl,
        )
      }

      // Honest Platform API Status Directory
      item {
        Spacer(Modifier.height(8.dp))
        Text(
          text = "External Platforms & API Transparency",
          style = MaterialTheme.typography.titleMedium,
        )
        Text(
          text = "AYNOX never scrapes closed websites or bypasses DRM/paywalls. Platforms below lack open public APIs:",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      items(safeNotices, key = { it.id }) { notice ->
        Card(
          shape = RoundedCornerShape(14.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                Text(notice.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
              }
              Text(
                notice.statusLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary,
              )
            }
            Text("Languages: ${notice.languages}", style = MaterialTheme.typography.labelSmall)
            Text(notice.explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { onOpenExternalUrl(notice.officialUrl) }) {
              Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Open Official Storefront")
            }
          }
        }
      }
    }
    }
  }

  if (uiState.showOpdsDialog) {
    OpdsConfigDialog(
      initial = opdsConfig,
      onDismiss = viewModel::closeOpdsDialog,
      onSave = viewModel::saveOpdsConfig,
    )
  }
}

@Composable
fun OpdsConfigDialog(
  initial: OpdsServerConfig,
  onDismiss: () -> Unit,
  onSave: (OpdsServerConfig) -> Unit,
) {
  var enabled by remember { mutableStateOf(initial.isEnabled || initial.catalogUrl.isNotBlank()) }
  var name by remember { mutableStateOf(initial.serverName) }
  var url by remember { mutableStateOf(initial.catalogUrl) }
  var username by remember { mutableStateOf(initial.username) }
  var password by remember { mutableStateOf(initial.password) }
  var token by remember { mutableStateOf(initial.bearerToken) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Configure OPDS Premium Server") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Enable Server", style = MaterialTheme.typography.bodyMedium)
          Switch(checked = enabled, onCheckedChange = { enabled = it })
        }
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("Server Label") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = url,
          onValueChange = { url = it },
          label = { Text("OPDS Atom URL (https://...)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = username,
          onValueChange = { username = it },
          label = { Text("Username (Basic Auth, optional)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = password,
          onValueChange = { password = it },
          label = { Text("Password (optional)") },
          singleLine = true,
          visualTransformation = PasswordVisualTransformation(),
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = token,
          onValueChange = { token = it },
          label = { Text("Bearer Token (optional)") },
          singleLine = true,
          visualTransformation = PasswordVisualTransformation(),
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onSave(
            OpdsServerConfig(
              isEnabled = enabled && url.isNotBlank(),
              serverName = name.ifBlank { "My OPDS Catalog" },
              catalogUrl = url.trim(),
              username = username.trim(),
              password = password,
              bearerToken = token.trim(),
            ),
          )
        },
      ) {
        Text("Save")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}
