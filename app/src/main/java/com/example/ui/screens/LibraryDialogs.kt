package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.media.LocalMediaStorage
import com.example.core.search.DuplicateGroup
import com.example.data.local.CollectionEntity
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.ReadingStatus
import com.example.ui.components.ShelfColorPaletteHex
import com.example.ui.components.ShelfCoverBannerArtwork
import com.example.ui.components.ShelfCoverPreset
import com.example.ui.theme.parseHexColorOrDefault
import kotlinx.coroutines.launch

@Composable
fun DuplicateManagerDialog(
  duplicateGroups: List<DuplicateGroup>,
  onDeleteDuplicate: (DownloadedBookEntity) -> Unit,
  onDismiss: () -> Unit,
) {
  val strings = LocalAynoxStrings.current
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(strings.duplicateManager) },
    text = {
      if (duplicateGroups.isEmpty()) {
        Text("No duplicate offline books detected across checksums, ISBNs, or title+author.", style = MaterialTheme.typography.bodyMedium)
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          items(duplicateGroups, key = { it.groupKey }) { group ->
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.surfaceVariant,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(group.displayTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(group.reason, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                group.books.forEachIndexed { idx, copy ->
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Column(modifier = Modifier.weight(1f)) {
                      Text(
                        text = "${copy.format} • ${(copy.fileSizeBytes / 1024L).coerceAtLeast(1)} KB • ${(copy.progressPercent * 100).toInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                      )
                      if (idx == 0) {
                        Text("Recommended to keep", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                      }
                    }
                    if (idx > 0) {
                      IconButton(onClick = { onDeleteDuplicate(copy) }, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.Filled.Delete, contentDescription = "Remove duplicate copy")
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) { Text(strings.close) }
    },
  )
}

@Composable
fun ReadingStatusPickerDialog(
  currentStatus: ReadingStatus,
  onSelectStatus: (ReadingStatus) -> Unit,
  onDismiss: () -> Unit,
) {
  val strings = LocalAynoxStrings.current
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Reading Status") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ReadingStatus.entries.forEach { st ->
          Row(
            modifier =
              Modifier
                .fillMaxWidth()
                .clickable {
                  onSelectStatus(st)
                  onDismiss()
                }
                .padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(st.label, style = MaterialTheme.typography.bodyMedium, fontWeight = if (st == currentStatus) FontWeight.Bold else FontWeight.Normal)
            if (st == currentStatus) {
              Text("Active", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
          }
        }
      }
    },
    confirmButton = { TextButton(onClick = onDismiss) { Text(strings.close) } },
  )
}

@Composable
fun BulkMoveCollectionDialog(
  collections: List<CollectionEntity>,
  onMoveToCollection: (Long) -> Unit,
  onCreateCollection: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val strings = LocalAynoxStrings.current
  var newName by remember { mutableStateOf("") }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(strings.addToCollection) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        collections.forEach { col ->
          Row(
            modifier =
              Modifier
                .fillMaxWidth()
                .clickable {
                  onMoveToCollection(col.id)
                  onDismiss()
                }
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(col.name, style = MaterialTheme.typography.bodyMedium)
            Text("Move", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
          }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          OutlinedTextField(
            value = newName,
            onValueChange = { newName = it },
            label = { Text(strings.newCollection) },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
          IconButton(
            onClick = {
              if (newName.isNotBlank()) {
                onCreateCollection(newName)
                newName = ""
              }
            },
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(Icons.Filled.Add, contentDescription = strings.create)
          }
        }
      }
    },
    confirmButton = { Button(onClick = onDismiss) { Text(strings.close) } },
  )
}

@Composable
fun ShelfEditorDialog(
  initialCollection: CollectionEntity? = null,
  onSave: (name: String, colorHex: String, coverPresetId: String, customCoverPath: String?) -> Unit,
  onDismiss: () -> Unit,
) {
  val strings = LocalAynoxStrings.current
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  var name by remember(initialCollection) { mutableStateOf(initialCollection?.name ?: "") }
  var colorHex by remember(initialCollection) { mutableStateOf(initialCollection?.colorHex ?: "#7C4DFF") }
  var coverPresetId by remember(initialCollection) { mutableStateOf(initialCollection?.coverPresetId ?: "DEFAULT") }
  var customCoverPath by remember(initialCollection) { mutableStateOf(initialCollection?.customCoverPath) }
  var isImportingImage by remember { mutableStateOf(false) }

  val photoPickerLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
      if (uri != null) {
        isImportingImage = true
        scope.launch {
          val res =
            LocalMediaStorage.copySelectedImageToInternal(
              context = context,
              sourceUri = uri,
              folderName = LocalMediaStorage.DIR_SHELF_COVERS,
              filePrefix = "shelf",
              maxDimensionPx = 640,
            )
          res.onSuccess { savedPath ->
            customCoverPath = savedPath
          }
          isImportingImage = false
        }
      }
    }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(if (initialCollection == null) strings.newCollection else strings.editShelf)
    },
    text = {
      LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        item {
          Box(
            modifier =
              Modifier
                .fillMaxWidth()
                .height(82.dp)
                .clip(RoundedCornerShape(16.dp)),
          ) {
            ShelfCoverBannerArtwork(
              coverPresetId = coverPresetId,
              colorHex = colorHex,
              customCoverPath = customCoverPath,
              modifier = Modifier.fillMaxWidth().height(82.dp),
            )
            Column(
              modifier =
                Modifier
                  .align(Alignment.CenterStart)
                  .padding(horizontal = 14.dp),
            ) {
              Text(
                text = name.ifBlank { strings.newCollection },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
              )
              Text(
                text = ShelfCoverPreset.fromId(coverPresetId).labelEn,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.85f),
              )
            }
          }
        }

        if (initialCollection == null) {
          item {
            Text(strings.quickTemplates, style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.height(4.dp))
            Row(
              modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              val isArabic = strings.myShelves == "رفوفي"
              val isFrench = strings.myShelves == "Mes étagères"
              listOf(
                ShelfCoverPreset.UNIVERSITY,
                ShelfCoverPreset.PROGRAMMING,
                ShelfCoverPreset.NOVELS,
                ShelfCoverPreset.FAVORITES,
              ).forEach { preset ->
                val label =
                  when {
                    isArabic -> preset.labelAr
                    isFrench -> preset.labelFr
                    else -> preset.labelEn
                  }
                AssistChip(
                  onClick = {
                    name = label
                    colorHex = preset.defaultColorHex
                    coverPresetId = preset.id
                  },
                  label = { Text(label) },
                )
              }
            }
          }
        }

        item {
          OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(strings.newCollection) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("shelf_name_input"),
          )
        }

        item {
          Text(strings.shelfColor, style = MaterialTheme.typography.labelMedium)
          Spacer(Modifier.height(6.dp))
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            ShelfColorPaletteHex.forEach { hex ->
              val swatch = parseHexColorOrDefault(hex, MaterialTheme.colorScheme.primary)
              val selected = colorHex.equals(hex, ignoreCase = true)
              Box(
                modifier =
                  Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(swatch)
                    .border(
                      width = if (selected) 3.dp else 1.dp,
                      color = if (selected) MaterialTheme.colorScheme.onSurface else Color.White.copy(alpha = 0.25f),
                      shape = CircleShape,
                    )
                    .clickable { colorHex = hex },
              )
            }
          }
        }

        item {
          Text(strings.shelfCover, style = MaterialTheme.typography.labelMedium)
          Spacer(Modifier.height(6.dp))
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            ShelfCoverPreset.entries.forEach { preset ->
              val isArabic = strings.myShelves == "رفوفي"
              val isFrench = strings.myShelves == "Mes étagères"
              val label =
                when {
                  isArabic -> preset.labelAr
                  isFrench -> preset.labelFr
                  else -> preset.labelEn
                }
              FilterChip(
                selected = coverPresetId == preset.id && customCoverPath == null,
                onClick = {
                  coverPresetId = preset.id
                  customCoverPath = null
                },
                leadingIcon = { Icon(preset.icon, contentDescription = null) },
                label = { Text(label) },
              )
            }
          }
        }

        item {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            OutlinedButton(
              onClick = {
                photoPickerLauncher.launch(
                  PickVisualMediaRequest(
                    ActivityResultContracts.PickVisualMedia.ImageOnly,
                  ),
                )
              },
              enabled = !isImportingImage,
              modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("shelf_pick_photo_btn"),
            ) {
              Text(if (isImportingImage) "…" else strings.chooseFromGallery, maxLines = 1)
            }
            if (!customCoverPath.isNullOrBlank()) {
              TextButton(onClick = { customCoverPath = null }) {
                Text(strings.delete)
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onSave(name.trim(), colorHex, coverPresetId, customCoverPath)
        },
        enabled = name.isNotBlank() && !isImportingImage,
        modifier = Modifier.testTag("shelf_save_btn"),
      ) {
        Text(if (initialCollection == null) strings.create else strings.save)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text(strings.cancel) }
    },
  )
}
