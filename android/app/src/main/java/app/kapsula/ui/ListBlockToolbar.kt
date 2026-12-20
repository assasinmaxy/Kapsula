package app.kapsula.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatIndentDecrease
import androidx.compose.material.icons.automirrored.filled.FormatIndentIncrease
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kapsula.R

internal object ListAssistTestTags {
    const val BAR = "list_assist_bar"
    const val OUTDENT = "list_assist_outdent"
    const val INDENT = "list_assist_indent"
    const val NUMBER_STYLE = "list_assist_number_style"
}

/**
 * Single-row accessory bar docked directly above [InsertBlockBar] while
 * editing a [BlockKind.BULLET] or [BlockKind.NUMBERED] block.
 */
@Composable
internal fun ListBlockAssistBar(
    currentLevel: Int,
    canOutdent: Boolean,
    canIndent: Boolean,
    isNumbered: Boolean,
    numberStyle: NumberedListStyle,
    onOutdent: () -> Unit,
    onIndent: () -> Unit,
    onToggleNumberStyle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.surfaceContainerLow,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag(ListAssistTestTags.BAR)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.outlineVariant)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .padding(horizontal = KapsulaDimens.space2),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(KapsulaDimens.space1)
            ) {
                val outdentLabel = stringResource(R.string.list_outdent)
                Box(
                    modifier = Modifier
                        .size(width = 44.dp, height = 34.dp)
                        .clip(RoundedCornerShape(KapsulaDimens.cornerSmall))
                        .alpha(if (canOutdent) 1f else 0.35f)
                        .clickable(enabled = canOutdent, onClick = onOutdent)
                        .testTag(ListAssistTestTags.OUTDENT)
                        .semantics { contentDescription = outdentLabel },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.FormatIndentDecrease,
                        contentDescription = null,
                        tint = colors.onSurface,
                        modifier = Modifier.size(18.dp)
                    )
                }

                val indentLabel = stringResource(R.string.list_indent)
                Box(
                    modifier = Modifier
                        .size(width = 44.dp, height = 34.dp)
                        .clip(RoundedCornerShape(KapsulaDimens.cornerSmall))
                        .alpha(if (canIndent) 1f else 0.35f)
                        .clickable(enabled = canIndent, onClick = onIndent)
                        .testTag(ListAssistTestTags.INDENT)
                        .semantics { contentDescription = indentLabel },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.FormatIndentIncrease,
                        contentDescription = null,
                        tint = colors.onSurface,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Text(
                    text = stringResource(R.string.list_level_indicator, currentLevel + 1),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = KapsulaDimens.space1)
                )

                Spacer(Modifier.weight(1f))

                if (isNumbered) {
                    val styleLabel = stringResource(R.string.list_number_style)
                    Box(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(RoundedCornerShape(KapsulaDimens.cornerSmall))
                            .background(colors.surfaceContainerHigh)
                            .clickable(onClick = onToggleNumberStyle)
                            .padding(horizontal = KapsulaDimens.space2)
                            .testTag(ListAssistTestTags.NUMBER_STYLE)
                            .semantics { contentDescription = styleLabel },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = numberStyle.label,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = styleLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
