package app.kapsula.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kapsula.R

/** Comfortable padding for buttons that may wrap to 2 lines on long locales. */
val KapsulaButtonContentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)

/** Reusable button label with safe multi-line wrapping and comfortable line height. */
@Composable
fun ButtonLabel(
    text: String,
    modifier: Modifier = Modifier,
    maxLines: Int = 3
) {
    Text(
        text = text,
        modifier = modifier,
        maxLines = maxLines,
        softWrap = true,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.labelLarge.copy(lineHeight = 18.sp)
    )
}

/** Flat, tonal card with a hairline border. No elevation, no blur. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun KapsulaCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    selected: Boolean = false,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(KapsulaDimens.cornerMedium)
    val bgColor = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val borderWidth = if (selected) 1.5.dp else KapsulaDimens.hairline
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    val base = modifier
        .clip(shape)
        .background(bgColor)
        .border(borderWidth, borderColor, shape)
    Box(
        modifier = when {
            onClick != null && onLongClick != null -> base.combinedClickable(
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick
            )
            onClick != null -> base.clickable(role = Role.Button, onClick = onClick)
            else -> base
        }
    ) {
        content()
    }
}

/** Section label used above groups of settings or lists. */
@Composable
fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = KapsulaDimens.space1, bottom = KapsulaDimens.space2)
    )
}

/** A settings row: leading icon, title, optional description, trailing content. */
@Composable
fun SettingsRow(
    icon: ImageVector?,
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val rowModifier = modifier
        .fillMaxWidth()
        .heightIn(min = KapsulaDimens.touchTarget + 24.dp)
        .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
    Row(
        modifier = rowModifier.padding(horizontal = KapsulaDimens.space3, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(KapsulaDimens.space3))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!description.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(KapsulaDimens.space2))
            trailing()
        }
    }
}

/** Inline status banner for errors, hints and confirmations. */
@Composable
fun StatusBanner(
    text: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    icon: ImageVector = Icons.Default.Info
) {
    val fg = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
    val bg = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer
    Surface(
        color = bg,
        shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = KapsulaDimens.space3, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(KapsulaDimens.space2))
            Text(text = text, style = MaterialTheme.typography.bodySmall, color = fg)
        }
    }
}

/** Empty-state block: a quiet icon, concise title, one-line guidance and an optional action. */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = KapsulaDimens.space4, vertical = KapsulaDimens.space4),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(KapsulaDimens.cornerLarge))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(26.dp)
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (action != null) {
            Spacer(Modifier.size(KapsulaDimens.space1))
            action()
        }
    }
}

/** Thin separator used between list rows. */
@Composable
fun HairlineDivider(color: Color = MaterialTheme.colorScheme.outlineVariant) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 1.dp)
            .background(color)
    )
}

/** Small status pill, e.g. "Read-only" or "Pinned". */
@Composable
fun MetaPill(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    val shape = RoundedCornerShape(percent = 50)
    Row(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .semantics(mergeDescendants = true) { },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium
        )
    }
}

/** Returns true when both password fields are non-empty and do not match. */
fun isPasswordMismatch(password: String, repeatPassword: String): Boolean =
    password.isNotEmpty() && repeatPassword.isNotEmpty() && password != repeatPassword

/** Keyboard options for password/PIN inputs so IMEs (e.g. Gboard) disable suggestions and learning. */
fun passwordKeyboardOptions(
    keyboardType: KeyboardType = KeyboardType.Password,
    imeAction: ImeAction = ImeAction.Default
): KeyboardOptions = KeyboardOptions(
    keyboardType = keyboardType,
    imeAction = imeAction,
    autoCorrectEnabled = false
)

/**
 * Reusable password/PIN input field with:
 * - explicit password [KeyboardType] so IMEs treat it as a password field,
 * - show/hide visibility toggle trailing icon,
 * - dark-red error styling when [isError] or [isMismatch] is true.
 */
@Composable
fun PasswordTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: @Composable (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Password,
    imeAction: ImeAction = ImeAction.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    isError: Boolean = false,
    isMismatch: Boolean = false,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
    showPasswordInitial: Boolean = false
) {
    var showPassword by remember { mutableStateOf(showPasswordInitial) }
    val hasError = isError || isMismatch
    val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val errorAccent = if (isDarkTheme) Color(0xFFB54139) else MaterialTheme.colorScheme.error
    val fieldColors = OutlinedTextFieldDefaults.colors(
        errorContainerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
        errorBorderColor = errorAccent,
        errorLabelColor = MaterialTheme.colorScheme.error,
        errorTextColor = MaterialTheme.colorScheme.error,
        errorTrailingIconColor = MaterialTheme.colorScheme.error,
        errorCursorColor = MaterialTheme.colorScheme.error
    )

    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = passwordKeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        keyboardActions = keyboardActions,
        trailingIcon = {
            IconButton(onClick = { showPassword = !showPassword }) {
                Icon(
                    imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = stringResource(
                        if (showPassword) R.string.hide_password else R.string.show_password
                    )
                )
            }
        },
        isError = hasError,
        enabled = enabled,
        singleLine = true,
        shape = shape,
        colors = fieldColors,
        modifier = modifier
    )
}
