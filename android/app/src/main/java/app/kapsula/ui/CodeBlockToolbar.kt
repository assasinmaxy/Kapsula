package app.kapsula.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kapsula.R

internal object CodeAssistTestTags {
    const val BAR = "code_assist_bar"
    const val PASTE = "code_assist_paste"
    const val DEL = "code_assist_del"
    const val LEFT = "code_assist_left"
    const val RIGHT = "code_assist_right"
    fun symbol(symbol: String): String = "code_assist_symbol_$symbol"
}

internal val CODE_ASSIST_SYMBOLS: List<String> = listOf(
    "/", ";", "<", ">", "[", "]", "{", "}", "~"
)

internal fun clampCodeSelection(selection: TextRange, length: Int): TextRange {
    val start = selection.start.coerceIn(0, length)
    val end = selection.end.coerceIn(0, length)
    return TextRange(start, end)
}

internal fun insertCodeSnippet(value: TextFieldValue, snippet: String): TextFieldValue {
    if (snippet.isEmpty()) return value
    val text = value.text
    val start = value.selection.min.coerceIn(0, text.length)
    val end = value.selection.max.coerceIn(0, text.length)
    val updated = text.substring(0, start) + snippet + text.substring(end)
    val nextCursor = start + snippet.length
    return TextFieldValue(updated, TextRange(nextCursor))
}

internal fun deleteCodeForwardOrSelection(value: TextFieldValue): TextFieldValue {
    val text = value.text
    val start = value.selection.min.coerceIn(0, text.length)
    val end = value.selection.max.coerceIn(0, text.length)
    if (start != end) {
        val updated = text.substring(0, start) + text.substring(end)
        return TextFieldValue(updated, TextRange(start))
    }
    if (start >= text.length) return value
    val updated = text.removeRange(start, start + 1)
    return TextFieldValue(updated, TextRange(start))
}

internal fun moveCodeCursorLeft(value: TextFieldValue): TextFieldValue {
    val text = value.text
    val start = value.selection.min.coerceIn(0, text.length)
    val end = value.selection.max.coerceIn(0, text.length)
    val nextPos = if (start != end) start else (start - 1).coerceAtLeast(0)
    return value.copy(selection = TextRange(nextPos))
}

internal fun moveCodeCursorRight(value: TextFieldValue): TextFieldValue {
    val text = value.text
    val start = value.selection.min.coerceIn(0, text.length)
    val end = value.selection.max.coerceIn(0, text.length)
    val nextPos = if (start != end) end else (end + 1).coerceAtMost(text.length)
    return value.copy(selection = TextRange(nextPos))
}

/**
 * Single-row accessory bar docked directly above [InsertBlockBar] while
 * editing a [BlockKind.CODE] block.
 */
@Composable
internal fun CodeBlockAssistBar(
    onPaste: () -> Unit,
    onInsertSymbol: (String) -> Unit,
    onDelete: () -> Unit,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.surfaceContainerLow,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag(CodeAssistTestTags.BAR)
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
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val pasteLabel = stringResource(R.string.code_paste)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(KapsulaDimens.cornerSmall))
                        .clickable(onClick = onPaste)
                        .testTag(CodeAssistTestTags.PASTE)
                        .semantics { contentDescription = pasteLabel },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentPaste,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }

                CODE_ASSIST_SYMBOLS.forEach { symbol ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(KapsulaDimens.cornerSmall))
                            .clickable { onInsertSymbol(symbol) }
                            .testTag(CodeAssistTestTags.symbol(symbol))
                            .semantics { contentDescription = symbol },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = symbol,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurface,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                val delLabel = stringResource(R.string.code_del)
                Box(
                    modifier = Modifier
                        .weight(1.35f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(KapsulaDimens.cornerSmall))
                        .background(Color.Transparent)
                        .clickable(onClick = onDelete)
                        .testTag(CodeAssistTestTags.DEL)
                        .semantics { contentDescription = delLabel },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "del",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                val leftLabel = stringResource(R.string.code_cursor_left)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(KapsulaDimens.cornerSmall))
                        .clickable(onClick = onMoveLeft)
                        .testTag(CodeAssistTestTags.LEFT)
                        .semantics { contentDescription = leftLabel },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }

                val rightLabel = stringResource(R.string.code_cursor_right)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(KapsulaDimens.cornerSmall))
                        .clickable(onClick = onMoveRight)
                        .testTag(CodeAssistTestTags.RIGHT)
                        .semantics { contentDescription = rightLabel },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.outlineVariant)
            )
        }
    }
}
