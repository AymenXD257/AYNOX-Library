package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.HistoryEdu
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.LibraryCategory
import com.example.core.model.ProviderDescriptor
import com.example.core.model.SourceAccessType
import com.example.core.model.SourceFunctionalityStatus
import com.example.core.recommendation.IslamicSubcategory

private val SpotlightShape16 = RoundedCornerShape(16.dp)
private val CategoryCardShape18 = RoundedCornerShape(18.dp)
private val CategoryIconShape12 = RoundedCornerShape(12.dp)
private val CatBadgeShape8 = RoundedCornerShape(8.dp)
private val CatBadgeShape6 = RoundedCornerShape(6.dp)

private fun formatSingleIntArg(template: String, value: Int): String {
  val dIdx = template.indexOf("%d")
  if (dIdx >= 0) return template.substring(0, dIdx) + value + template.substring(dIdx + 2)
  val pIdx = template.indexOf("%1\$d")
  if (pIdx >= 0) return template.substring(0, pIdx) + value + template.substring(pIdx + 4)
  return String.format(java.util.Locale.US, template, value)
}

internal data class CategoryVisualSpec(
  val icon: ImageVector,
  val accentColor: Color,
)

@Composable
internal fun categoryVisualSpec(category: LibraryCategory): CategoryVisualSpec {
  val cs = MaterialTheme.colorScheme
  return when (category) {
    LibraryCategory.MATH_STATS -> CategoryVisualSpec(Icons.Filled.Calculate, cs.primary)
    LibraryCategory.CS_PROGRAMMING -> CategoryVisualSpec(Icons.Filled.Code, cs.secondary)
    LibraryCategory.SCIENCE_ENGINEERING -> CategoryVisualSpec(Icons.Filled.Science, cs.tertiary)
    LibraryCategory.ACADEMIC_RESEARCH -> CategoryVisualSpec(Icons.Filled.School, cs.primary)
    LibraryCategory.OPEN_TEXTBOOKS -> CategoryVisualSpec(Icons.AutoMirrored.Filled.MenuBook, cs.secondary)
    LibraryCategory.ARABIC_LIBRARIES -> CategoryVisualSpec(Icons.Filled.Translate, cs.tertiary)
    LibraryCategory.FRENCH_LIBRARIES -> CategoryVisualSpec(Icons.Filled.Language, cs.primary)
    LibraryCategory.ENGLISH_LIBRARIES -> CategoryVisualSpec(Icons.AutoMirrored.Filled.LibraryBooks, cs.secondary)
    LibraryCategory.HISTORY_HUMANITIES -> CategoryVisualSpec(Icons.Filled.HistoryEdu, cs.tertiary)
    LibraryCategory.LITERATURE_PUBLIC_DOMAIN -> CategoryVisualSpec(Icons.Filled.AutoStories, cs.primary)
    LibraryCategory.ISLAMIC_HERITAGE -> CategoryVisualSpec(Icons.Filled.AccountBalance, cs.secondary)
    LibraryCategory.GENERAL_MULTIDISCIPLINARY -> CategoryVisualSpec(Icons.Filled.Public, cs.tertiary)
  }
}

private data class FeaturedCatalogSpotlight(
  val id: String,
  val title: String,
  val subtitle: String,
  val query: String,
  val category: LibraryCategory,
  val accessLabel: String,
)

private val featuredSpotlights =
  listOf(
    FeaturedCatalogSpotlight("exo7_cours", "Exo7 Maths", "FR • PDF Courses", "Exo7", LibraryCategory.MATH_STATS, "Open Access"),
    FeaturedCatalogSpotlight("numdam_oai", "Numdam", "FR/EN • Math Archive", "Algebra", LibraryCategory.MATH_STATS, "Open Access"),
    FeaturedCatalogSpotlight("gutendex", "Project Gutenberg", "70k+ Classics", "Shakespeare", LibraryCategory.LITERATURE_PUBLIC_DOMAIN, "Public Domain"),
    FeaturedCatalogSpotlight("openstax", "OpenStax", "Peer-Reviewed PDFs", "Calculus", LibraryCategory.OPEN_TEXTBOOKS, "Open Access"),
    FeaturedCatalogSpotlight("theses_fr", "Theses.fr", "French Doctoral", "Informatique", LibraryCategory.ACADEMIC_RESEARCH, "Open Access"),
    FeaturedCatalogSpotlight("islamhouse_api", "IslamHouse", "AR/EN/FR Books", "Arabic", LibraryCategory.ISLAMIC_HERITAGE, "Free"),
    FeaturedCatalogSpotlight("loc_books", "Library of Congress", "Historic Archive", "History", LibraryCategory.HISTORY_HUMANITIES, "Public Domain"),
  )

@Composable
fun FeaturedLibrariesStrip(
  onOpenCategoryAndSearch: (LibraryCategory, String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val strings = LocalAynoxStrings.current
  Column(
    modifier = modifier.fillMaxWidth().testTag("featured_libraries_strip"),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Icon(
        imageVector = Icons.Filled.Bolt,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(18.dp),
      )
      Text(
        text = strings.featuredSourcesLabel,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
      )
    }
    LazyRow(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      items(featuredSpotlights, key = { it.id }, contentType = { "featured_spotlight" }) { spot ->
        val spec = categoryVisualSpec(spot.category)
        val surfaceHigh = MaterialTheme.colorScheme.surfaceContainerHigh
        val spotBorder = remember(spec.accentColor) { BorderStroke(1.dp, spec.accentColor.copy(alpha = 0.35f)) }
        val spotBg = remember(surfaceHigh, spec.accentColor) { lerp(surfaceHigh, spec.accentColor, 0.10f) }
        Card(
          onClick = { onOpenCategoryAndSearch(spot.category, spot.query) },
          shape = SpotlightShape16,
          colors = CardDefaults.cardColors(containerColor = spotBg),
          border = spotBorder,
          elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
          modifier = Modifier.width(168.dp).testTag("featured_library_${spot.id}"),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = spec.icon,
                contentDescription = null,
                tint = spec.accentColor,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = spot.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Text(
              text = spot.subtitle,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Box(
              modifier =
                Modifier
                  .background(MaterialTheme.colorScheme.surfaceContainer, CatBadgeShape6)
                  .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
              Text(
                text = spot.accessLabel,
                style = MaterialTheme.typography.labelSmall,
                color = spec.accentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
fun LibraryCategoryGridCard(
  category: LibraryCategory,
  sourceCount: Int,
  enabledCount: Int,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  localBookCount: Int = 0,
) {
  val strings = LocalAynoxStrings.current
  val lang = strings.inferredLanguage()
  val spec = categoryVisualSpec(category)
  val outlineColor = MaterialTheme.colorScheme.outline
  val cardBorder = remember(outlineColor) { BorderStroke(1.dp, outlineColor.copy(alpha = 0.50f)) }

  Card(
    onClick = onClick,
    shape = CategoryCardShape18,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    border = cardBorder,
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    modifier = modifier.testTag("category_card_${category.id}"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier =
            Modifier
              .size(38.dp)
              .background(spec.accentColor.copy(alpha = 0.16f), CategoryIconShape12),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = spec.icon,
            contentDescription = null,
            tint = spec.accentColor,
            modifier = Modifier.size(20.dp),
          )
        }
        Box(
          modifier =
            Modifier
              .background(MaterialTheme.colorScheme.surfaceContainer, CatBadgeShape8)
              .padding(horizontal = 7.dp, vertical = 3.dp),
        ) {
          Text(
            text = formatSingleIntArg(strings.sourcesCountFormat, sourceCount),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = spec.accentColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      Text(
        text = strings.libraryCategoryTitle(category, lang),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = strings.libraryCategoryDesc(category, lang),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "$enabledCount / $sourceCount active",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = formatSingleIntArg(strings.extra.availableBooksCountFormat, localBookCount),
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.SemiBold,
          color = spec.accentColor,
          modifier = Modifier.testTag("category_book_count_${category.id}"),
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CategoryDetailHeader(
  category: LibraryCategory,
  categoryProviders: List<ProviderDescriptor>,
  disabledProviderIds: Set<String>,
  selectedAccessType: SourceAccessType?,
  selectedProviderIds: Set<String>,
  onBackToCategories: () -> Unit,
  onExploreTopBooks: () -> Unit,
  onSelectTopic: (String) -> Unit,
  onSelectAccessType: (SourceAccessType?) -> Unit,
  onSelectSingleProvider: (String) -> Unit,
  modifier: Modifier = Modifier,
  selectedIslamicSubcategory: IslamicSubcategory = IslamicSubcategory.ALL,
  onSelectIslamicSubcategory: (IslamicSubcategory) -> Unit = {},
  localBookCount: Int = 0,
) {
  val strings = LocalAynoxStrings.current
  val lang = strings.inferredLanguage()
  val spec = categoryVisualSpec(category)
  val enabledCount =
    remember(categoryProviders, disabledProviderIds) {
      categoryProviders.count { it.id !in disabledProviderIds }
    }

  Surface(
    shape = RoundedCornerShape(20.dp),
    color = lerp(MaterialTheme.colorScheme.surfaceContainerHigh, spec.accentColor, 0.08f),
    border = BorderStroke(1.dp, spec.accentColor.copy(alpha = 0.35f)),
    modifier = modifier.fillMaxWidth().testTag("category_detail_header"),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        IconButton(
          onClick = onBackToCategories,
          modifier =
            Modifier
              .minimumInteractiveComponentSize()
              .testTag("category_back_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = strings.backToCategories,
            tint = spec.accentColor,
          )
        }
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = spec.accentColor.copy(alpha = 0.16f),
          modifier = Modifier.size(40.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(spec.icon, contentDescription = null, tint = spec.accentColor, modifier = Modifier.size(22.dp))
          }
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = strings.libraryCategoryTitle(category, lang),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "$enabledCount / ${categoryProviders.size} ${strings.sourcesCountFormat.format(categoryProviders.size).substringAfter(" ")} • ${strings.extra.availableBooksCountFormat.format(localBookCount)}",
            style = MaterialTheme.typography.labelSmall,
            color = spec.accentColor,
          )
        }
      }

      Text(
        text = strings.libraryCategoryDesc(category, lang),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      Button(
        onClick = onExploreTopBooks,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().testTag("category_explore_top_books_btn"),
      ) {
        Icon(Icons.Filled.Explore, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(strings.browseFeaturedCategoryBooks)
      }

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        category.sampleQueries.forEach { sample ->
          AssistChip(
            onClick = { onSelectTopic(sample) },
            label = { Text(sample, maxLines = 1) },
          )
        }
      }

      if (category == LibraryCategory.ISLAMIC_HERITAGE) {
        LazyRow(
          modifier = Modifier.fillMaxWidth().testTag("discover_islamic_subcategories"),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          items(IslamicSubcategory.entries, key = { it.id }) { sub ->
            FilterChip(
              selected = selectedIslamicSubcategory == sub,
              onClick = { onSelectIslamicSubcategory(sub) },
              label = { Text(sub.localizedTitle(strings), maxLines = 1) },
              modifier = Modifier.testTag("islamic_subcat_${sub.id}"),
            )
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        FilterChip(
          selected = selectedAccessType == null,
          onClick = { onSelectAccessType(null) },
          label = { Text(strings.exploreAll, maxLines = 1) },
          modifier = Modifier.testTag("category_access_chip_all"),
        )
        listOf(
          SourceAccessType.PUBLIC_DOMAIN,
          SourceAccessType.OPEN_ACCESS,
          SourceAccessType.FREE,
        ).forEach { access ->
          FilterChip(
            selected = selectedAccessType == access,
            onClick = { onSelectAccessType(if (selectedAccessType == access) null else access) },
            label = { Text(strings.accessTypeLabel(access), maxLines = 1) },
            modifier = Modifier.testTag("category_access_chip_${access.name.lowercase()}"),
          )
        }
      }

      Text(
        text = "${strings.allSourcesInCategory} (${categoryProviders.size})",
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
      )
      LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        items(categoryProviders, key = { it.id }, contentType = { "category_source_chip" }) { provider ->
          val isSelected = provider.id in selectedProviderIds
          val isDisabled = provider.id in disabledProviderIds
          FilterChip(
            selected = isSelected,
            enabled = !isDisabled,
            onClick = { onSelectSingleProvider(provider.id) },
            leadingIcon = {
              Icon(
                imageVector =
                  when (provider.functionalityStatus) {
                    SourceFunctionalityStatus.FULLY_FUNCTIONAL -> Icons.Filled.CheckCircle
                    SourceFunctionalityStatus.RESTRICTED, SourceFunctionalityStatus.UNAVAILABLE -> Icons.Filled.Lock
                    SourceFunctionalityStatus.SEARCH_ONLY -> Icons.Filled.Public
                  },
                contentDescription = null,
                modifier = Modifier.size(14.dp),
              )
            },
            label = {
              Text(
                text = provider.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            },
            modifier = Modifier.testTag("category_source_chip_${provider.id}"),
          )
        }
      }
    }
  }
}
