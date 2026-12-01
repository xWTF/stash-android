package wtf.x.android.stash.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import wtf.x.android.stash.R
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Stash 3-state half-star tap logic for star `N` in `1..5`:
 * 1) Tap star `N` when not at `N` or `N - 0.5` -> Full `N` stars (`N * 20`)
 * 2) Tap the same star `N` again -> Half star `N - 0.5` (`N * 20 - 10`)
 * 3) Tap the same star `N` a 3rd time -> Clear rating (`null`)
 */
fun computeNextHalfStarRating(currentRating100: Int?, tappedStar: Int): Int? {
    val star = tappedStar.coerceIn(1, 5)
    val fullVal = star * 20
    val halfVal = fullVal - 10
    val snapped = currentRating100?.let { ((it + 5) / 10) * 10 }
    return when (snapped) {
        fullVal -> halfVal
        halfVal -> null
        else -> fullVal
    }
}

@Composable
fun FiveStarRatingBar(
    rating100: Int?,
    onRatingChanged: (Int?) -> Unit,
    modifier: Modifier = Modifier,
    starSize: Dp = 28.dp,
    activeColor: Color = Color(0xFFFFC107),
    inactiveColor: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    val r = rating100 ?: 0
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        for (star in 1..5) {
            val fullThreshold = star * 20
            val halfThreshold = fullThreshold - 10
            val iconRes = when {
                rating100 != null && r >= fullThreshold - 4 -> R.drawable.ic_star_filled
                rating100 != null && r >= halfThreshold - 4 -> R.drawable.ic_star_half
                else -> R.drawable.ic_star_outline
            }
            val isLit = rating100 != null && r >= halfThreshold - 4
            Icon(
                painter = painterResource(iconRes),
                contentDescription = "Star $star",
                tint = if (isLit) activeColor else inactiveColor,
                modifier = Modifier
                    .size(starSize)
                    .clip(CircleShape)
                    .clickable {
                        onRatingChanged(computeNextHalfStarRating(rating100, star))
                    }
                    .padding(2.dp)
            )
        }
    }
}

@Composable
fun MetadataEditSheet(
    sheetTitle: String,
    initialTitle: String,
    initialDetails: String,
    initialRating100: Int?,
    initialOrganized: Boolean?,
    showTitleField: Boolean = true,
    onSave: (title: String, details: String, rating100: Int?, organized: Boolean?) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }
    var details by remember(initialDetails) { mutableStateOf(initialDetails) }
    var rating100 by remember(initialRating100) {
        mutableStateOf(initialRating100?.takeIf { it > 0 })
    }
    var organized by remember(initialOrganized) { mutableStateOf(initialOrganized ?: false) }

    StableModalBottomSheet(
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(sheetTitle, style = MaterialTheme.typography.titleLarge)

            if (showTitleField) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.label_title_or_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            OutlinedTextField(
                value = details,
                onValueChange = { details = it },
                label = { Text(stringResource(R.string.label_details_or_notes)) },
                minLines = 2,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val r = rating100
                val ratingLabel = stringResource(R.string.sort_rating)
                Text(
                    text = if (r != null) {
                        "$ratingLabel: $r / 100 (${String.format(Locale.US, "%.1f", r / 20f)} ★)"
                    } else {
                        "$ratingLabel: ${stringResource(R.string.state_unrated)}"
                    },
                    style = MaterialTheme.typography.titleSmall
                )
                if (rating100 != null) {
                    TextButton(onClick = { rating100 = null }) {
                        Text(stringResource(R.string.action_clear_rating))
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                FiveStarRatingBar(
                    rating100 = rating100,
                    onRatingChanged = { rating100 = it },
                    starSize = 36.dp
                )
            }

            Slider(
                value = (rating100 ?: 0).toFloat(),
                onValueChange = { v ->
                    val rounded = v.roundToInt()
                    rating100 = if (rounded >= 1) rounded else null
                },
                valueRange = 0f..100f
            )

            if (initialOrganized != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.label_mark_organized), style = MaterialTheme.typography.titleSmall)
                    Switch(checked = organized, onCheckedChange = { organized = it })
                }
            }

            Spacer(Modifier.height(4.dp))
            Button(
                onClick = {
                    onSave(
                        title.trim(),
                        details.trim(),
                        rating100?.coerceIn(1, 100),
                        if (initialOrganized != null) organized else null
                    )
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.action_save))
            }
        }
    }
}
