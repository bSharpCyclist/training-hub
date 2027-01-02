package com.traininghub.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.traininghub.app.domain.model.ExerciseSource
import com.traininghub.app.ui.theme.ChartPalette
import com.traininghub.app.ui.theme.LocalAppChromeColors

/**
 * Branded Option B (Subtle Sage) top header bar that extends seamlessly behind the
 * Android status bar (eliminating double top-inset whitespace) and finishes with a
 * crisp 2dp emerald bottom accent border.
 */
@Composable
fun TrainingHubTopBar(
    title: String,
    subtitle: String? = null,
    showBrandEyebrow: Boolean = true,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val chrome = LocalAppChromeColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(chrome.headerBackground)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = if (navigationIcon != null) 4.dp else 16.dp,
                    end = 8.dp,
                    top = 8.dp,
                    bottom = 10.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (navigationIcon != null) {
                CompositionLocalProvider(LocalContentColor provides chrome.headerIcon) {
                    navigationIcon()
                }
                Spacer(Modifier.width(4.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                if (showBrandEyebrow) {
                    Text(
                        text = "TRAINING HUB",
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        letterSpacing = 1.sp,
                        fontWeight = FontWeight.Bold,
                        color = chrome.headerEyebrow
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = chrome.headerTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = chrome.headerSubtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            CompositionLocalProvider(LocalContentColor provides chrome.headerIcon) {
                Row(verticalAlignment = Alignment.CenterVertically, content = actions)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(chrome.headerAccentLine)
        )
    }
}

internal fun sourceBadgeLabel(source: String): String? = when {
    source.equals(ExerciseSource.LOCAL, ignoreCase = true) -> "Local"
    source.equals(ExerciseSource.HEVY, ignoreCase = true) -> "Hevy"
    else -> null
}

@Composable
fun SourceBadge(
    source: String,
    modifier: Modifier = Modifier
) {
    val label = sourceBadgeLabel(source) ?: return
    val tint = if (label == "Local") ChartPalette.SeriesEmerald else ChartPalette.SeriesBlue
    Surface(
        color = tint.copy(alpha = 0.14f),
        shape = RoundedCornerShape(6.dp),
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = tint,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
        )
    }
}

@Composable
fun RecoveryBadge(
    label: String = "Recovery",
    modifier: Modifier = Modifier
) {
    val tint = ChartPalette.SeriesTeal
    Surface(
        color = tint.copy(alpha = 0.14f),
        shape = RoundedCornerShape(6.dp),
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = tint,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
        )
    }
}
