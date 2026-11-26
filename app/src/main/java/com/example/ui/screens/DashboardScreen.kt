package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.i18n.LocalAynoxStrings
import com.example.ui.viewmodel.DashboardViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
  viewModel: DashboardViewModel,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val strings = LocalAynoxStrings.current
  val stats by viewModel.stats.collectAsStateWithLifecycle()
  var showEditGoals by remember { mutableStateOf(false) }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(strings.dashboardTitle, fontWeight = FontWeight.Bold) },
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize()) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.close)
          }
        },
        actions = {
          IconButton(
            onClick = { showEditGoals = true },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("dashboard_edit_goals_btn"),
          ) {
            Icon(Icons.Filled.Edit, contentDescription = "Edit reading goals")
          }
        },
      )
    },
    modifier = modifier.testTag("dashboard_screen"),
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        if (stats.totalMinutes == 0 && stats.totalPagesOrChapters == 0 && stats.booksStarted == 0) {
          item {
            Surface(
              shape = RoundedCornerShape(16.dp),
              color = MaterialTheme.colorScheme.secondaryContainer,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("No Recorded Reading Sessions Yet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                  "Open any downloaded or imported book in AYNOX Reader. Your real reading duration, peak hour, streak, and speed appear here automatically.",
                  style = MaterialTheme.typography.bodySmall,
                )
              }
            }
          }
        }

        // Daily & Monthly Goals Card
        item {
          Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text("READING GOALS", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                  Icon(Icons.Filled.LocalFireDepartment, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                  Text("${stats.currentStreakDays}d streak", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
              }

              GoalProgressBar(
                label = "Daily Minutes",
                current = stats.todayMinutes,
                target = stats.dailyGoalMinutes,
                unit = "m",
              )
              GoalProgressBar(
                label = "Daily Pages / Slices",
                current = stats.todayPages,
                target = stats.dailyGoalPages,
                unit = "",
              )
              GoalProgressBar(
                label = "Monthly Completed Books",
                current = stats.monthlyCompletedBooks,
                target = stats.monthlyGoalBooks,
                unit = "",
              )
            }
          }
        }

        // Reading by Hour (Histogram inspired by Statistics design)
        item {
          Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text("READING BY HOUR", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Text("All Time", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
              }
              val peakColor = MaterialTheme.colorScheme.secondary
              val barColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
              Canvas(modifier = Modifier.fillMaxWidth().height(92.dp)) {
                val maxVal = (stats.minutesByHour.maxOrNull() ?: 1).coerceAtLeast(1)
                val barSlot = size.width / 24f
                val barW = (barSlot * 0.65f).coerceAtLeast(3f)
                stats.minutesByHour.forEachIndexed { hour, mins ->
                  val ratio = mins.toFloat() / maxVal.toFloat()
                  val barH = (size.height * ratio).coerceAtLeast(if (mins > 0) 6f else 3f)
                  val x = hour * barSlot + (barSlot - barW) / 2f
                  val y = size.height - barH
                  drawRoundRect(
                    color = if (hour == stats.peakHour && mins > 0) peakColor else barColor,
                    topLeft = Offset(x, y),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(4f, 4f),
                  )
                }
              }
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                  Text(formatDurationMinutes(stats.totalMinutes), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                  Text("Total Reading Time", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.End) {
                  Text(
                    text = if (stats.peakHourMinutes > 0) String.format(java.util.Locale.US, "%02d:00", stats.peakHour) else "—",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                  )
                  Text("Peak Hour", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
              }
            }
          }
        }

        // Bento Summary Grid (Books / Pages / Authors / Avg Speed)
        item {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatBentoTile(value = stats.booksCompleted.toString(), label = "Books Finished", modifier = Modifier.weight(1f))
            StatBentoTile(value = stats.totalPagesOrChapters.toString(), label = "Pages / Slices", modifier = Modifier.weight(1f))
            StatBentoTile(value = stats.uniqueAuthorsCount.toString(), label = "Authors", modifier = Modifier.weight(1f))
          }
        }

        item {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatBentoTile(value = stats.booksStarted.toString(), label = "Books Started", modifier = Modifier.weight(1f))
            StatBentoTile(
              value = String.format(java.util.Locale.US, "%.1f /hr", stats.avgPagesPerHour),
              label = "Reading Speed",
              modifier = Modifier.weight(1f),
            )
            StatBentoTile(value = "${stats.todayMinutes}m", label = "Read Today", modifier = Modifier.weight(1f))
          }
        }

        // 42-Day Reading Calendar Heatmap
        item {
          Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("READING CALENDAR", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Text("Last 42 Days", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
              val maxDay = (stats.dailyActivityLast42Days.maxOrNull() ?: 1).coerceAtLeast(1)
              val activeBase = Color(0xFF2FA86E)
              val inactiveBg = MaterialTheme.colorScheme.surface
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (row in 0 until 3) {
                  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (col in 0 until 14) {
                      val idx = row * 14 + col
                      val mins = stats.dailyActivityLast42Days.getOrElse(idx) { 0 }
                      val intensity =
                        when {
                          mins <= 0 -> 0f
                          mins >= maxDay * 0.7f -> 1f
                          mins >= maxDay * 0.35f -> 0.65f
                          else -> 0.35f
                        }
                      Box(
                        modifier =
                          Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (intensity == 0f) inactiveBg else activeBase.copy(alpha = intensity)),
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  if (showEditGoals) {
    var minText by remember { mutableStateOf(stats.dailyGoalMinutes.toString()) }
    var pageText by remember { mutableStateOf(stats.dailyGoalPages.toString()) }
    var bookText by remember { mutableStateOf(stats.monthlyGoalBooks.toString()) }

    AlertDialog(
      onDismissRequest = { showEditGoals = false },
      title = { Text("Customize Reading Goals") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(
            value = minText,
            onValueChange = { minText = it.filter(Char::isDigit) },
            label = { Text("Daily Reading Minutes") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
          )
          OutlinedTextField(
            value = pageText,
            onValueChange = { pageText = it.filter(Char::isDigit) },
            label = { Text("Daily Pages / Slices") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
          )
          OutlinedTextField(
            value = bookText,
            onValueChange = { bookText = it.filter(Char::isDigit) },
            label = { Text("Monthly Books Goal") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.updateGoals(
              dailyMinutes = minText.toIntOrNull() ?: stats.dailyGoalMinutes,
              dailyPages = pageText.toIntOrNull() ?: stats.dailyGoalPages,
              monthlyBooks = bookText.toIntOrNull() ?: stats.monthlyGoalBooks,
            )
            showEditGoals = false
          },
        ) { Text(strings.save) }
      },
      dismissButton = {
        TextButton(onClick = { showEditGoals = false }) { Text(strings.cancel) }
      },
    )
  }
}

@Composable
private fun GoalProgressBar(
  label: String,
  current: Int,
  target: Int,
  unit: String,
) {
  val safeTarget = target.coerceAtLeast(1)
  val progress = (current.toFloat() / safeTarget.toFloat()).coerceIn(0f, 1f)
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(label, style = MaterialTheme.typography.bodySmall)
      Text("$current$unit / $target$unit", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
    }
    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
  }
}

@Composable
private fun StatBentoTile(
  value: String,
  label: String,
  modifier: Modifier = Modifier,
) {
  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      horizontalAlignment = Alignment.Start,
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
      Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}

private fun formatDurationMinutes(minutes: Int): String =
  if (minutes >= 60) "${minutes / 60}h ${minutes % 60}m" else "${minutes}m"
