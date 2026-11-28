package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.CategoryStats
import com.example.model.InboxCategory
import com.example.model.formatByteSize

@Composable
fun InboxCategoriesCarousel(
    stats: List<CategoryStats>,
    selectedCategory: InboxCategory,
    onSelectCategory: (InboxCategory) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()

    LaunchedEffect(selectedCategory) {
        val index = stats.indexOfFirst { it.category == selectedCategory }
        if (index >= 0) {
            listState.animateScrollToItem(index)
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        LazyRow(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("inbox_categories_carousel"),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(stats, key = { it.category.name }) { stat ->
                InboxCategoryCard(
                    stat = stat,
                    isSelected = stat.category == selectedCategory,
                    onClick = { onSelectCategory(stat.category) }
                )
            }
        }
    }
}

@Composable
private fun InboxCategoryCard(
    stat: CategoryStats,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val visual = stat.category.visualStyle()
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) visual.container else MaterialTheme.colorScheme.surface,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "category_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) visual.accent else MaterialTheme.colorScheme.outlineVariant,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "category_border"
    )
    val borderWidth by animateDpAsState(
        targetValue = if (isSelected) 2.dp else 1.dp,
        label = "category_border_width"
    )

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        border = BorderStroke(borderWidth, borderColor),
        tonalElevation = if (isSelected) 3.dp else 0.dp,
        shadowElevation = if (isSelected) 2.dp else 0.dp,
        modifier = Modifier
            .width(156.dp)
            .testTag("inbox_category_${stat.category.name.lowercase()}")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = visual.accent.copy(alpha = 0.16f),
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = visual.icon,
                        contentDescription = stat.category.displayName,
                        tint = visual.accent,
                        modifier = Modifier.padding(7.dp)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isSelected) visual.accent else MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = "${stat.count}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isSelected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = stat.category.displayName,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = if (stat.count == 0) "Empty" else formatByteSize(stat.totalBytes),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
