package app.kapsula.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.kapsula.R

enum class KeysAccessFocusTarget {
    APP,
    DATABASE,
    CLOUD,
    SERVER
}

internal object KeysAndAccessTestTags {
    const val SCREEN = "keys_access_screen"
    const val CARD_APP = "keys_access_card_app"
    const val CARD_DATABASE = "keys_access_card_db"
    const val DECRYPT_REQUIREMENTS = "keys_access_decrypt_req"
    const val CARD_SYNC = "keys_access_card_sync"
    const val CLOUD_BLOCK = "keys_access_cloud_block"
    const val SERVER_BLOCK = "keys_access_server_block"
    const val MAIN_RULE = "keys_access_main_rule"
    const val SECURITY_ENTRY = "security_keys_access_row"
    const val CLOUD_HINT_LINK = "cloud_keys_access_link"
    const val SERVER_HINT_LINK = "server_keys_access_link"
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun KeysAndAccessSection(
    focusTarget: KeysAccessFocusTarget? = null,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val scrollState = rememberScrollState()

    val appRequester = remember { BringIntoViewRequester() }
    val databaseRequester = remember { BringIntoViewRequester() }
    val cloudRequester = remember { BringIntoViewRequester() }
    val serverRequester = remember { BringIntoViewRequester() }

    LaunchedEffect(focusTarget) {
        when (focusTarget) {
            KeysAccessFocusTarget.APP -> appRequester.bringIntoView()
            KeysAccessFocusTarget.DATABASE -> databaseRequester.bringIntoView()
            KeysAccessFocusTarget.CLOUD -> cloudRequester.bringIntoView()
            KeysAccessFocusTarget.SERVER -> serverRequester.bringIntoView()
            null -> Unit
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = KapsulaDimens.space3)
            .testTag(KeysAndAccessTestTags.SCREEN),
        verticalArrangement = Arrangement.spacedBy(KapsulaDimens.space3)
    ) {
        Spacer(Modifier.height(KapsulaDimens.space1))

        Text(
            text = stringResource(R.string.keys_access_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant
        )

        // Card 1: App (this phone only)
        KeysAccessCard(
            icon = Icons.Default.PhoneAndroid,
            title = stringResource(R.string.keys_access_app_title),
            subtitle = stringResource(R.string.keys_access_app_subtitle),
            accentColor = colors.secondary,
            highlighted = focusTarget == KeysAccessFocusTarget.APP,
            modifier = Modifier
                .bringIntoViewRequester(appRequester)
                .testTag(KeysAndAccessTestTags.CARD_APP)
        ) {
            Text(
                text = stringResource(R.string.keys_access_app_body),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface
            )
            Surface(
                color = colors.surfaceContainerHigh,
                shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.keys_access_app_forgot),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(KapsulaDimens.space2)
                )
            }
        }

        // Card 2: Database (your notes)
        KeysAccessCard(
            icon = Icons.Default.Key,
            title = stringResource(R.string.keys_access_db_title),
            subtitle = stringResource(R.string.keys_access_db_subtitle),
            accentColor = colors.primary,
            highlighted = focusTarget == KeysAccessFocusTarget.DATABASE,
            modifier = Modifier
                .bringIntoViewRequester(databaseRequester)
                .testTag(KeysAndAccessTestTags.CARD_DATABASE)
        ) {
            Text(
                text = stringResource(R.string.keys_access_db_body),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface
            )

            Surface(
                color = colors.surfaceContainer,
                shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = KapsulaDimens.hairline,
                        color = colors.outlineVariant,
                        shape = RoundedCornerShape(KapsulaDimens.cornerSmall)
                    )
                    .testTag(KeysAndAccessTestTags.DECRYPT_REQUIREMENTS)
            ) {
                Column(
                    modifier = Modifier.padding(KapsulaDimens.space3),
                    verticalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
                ) {
                    Text(
                        text = stringResource(R.string.keys_access_db_req_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                    RequirementBulletRow(
                        icon = Icons.Default.CheckCircle,
                        tint = colors.primary,
                        text = stringResource(R.string.keys_access_db_req_archive)
                    )
                    RequirementBulletRow(
                        icon = Icons.Default.CheckCircle,
                        tint = colors.primary,
                        text = stringResource(R.string.keys_access_db_req_key)
                    )
                    RequirementBulletRow(
                        icon = Icons.Default.CheckCircle,
                        tint = colors.primary,
                        text = stringResource(R.string.keys_access_db_req_password)
                    )
                    HairlineDivider()
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Cancel,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(16.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.keys_access_db_not_needed_title),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface
                            )
                            Text(
                                text = stringResource(R.string.keys_access_db_not_needed_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Surface(
                color = colors.errorContainer,
                shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(KapsulaDimens.space2),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = colors.onErrorContainer,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.keys_access_db_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onErrorContainer
                    )
                }
            }
        }

        // Card 3: Sync (choose one or both)
        KeysAccessCard(
            icon = Icons.Default.Sync,
            title = stringResource(R.string.keys_access_sync_title),
            subtitle = stringResource(R.string.keys_access_sync_subtitle),
            accentColor = colors.tertiary,
            highlighted = focusTarget == KeysAccessFocusTarget.CLOUD ||
                focusTarget == KeysAccessFocusTarget.SERVER,
            modifier = Modifier.testTag(KeysAndAccessTestTags.CARD_SYNC)
        ) {
            SyncRoleSubCard(
                icon = Icons.Default.Cloud,
                title = stringResource(R.string.keys_access_cloud_title),
                body = stringResource(R.string.keys_access_cloud_body),
                highlighted = focusTarget == KeysAccessFocusTarget.CLOUD,
                modifier = Modifier
                    .bringIntoViewRequester(cloudRequester)
                    .testTag(KeysAndAccessTestTags.CLOUD_BLOCK)
            )
            SyncRoleSubCard(
                icon = Icons.Default.Dns,
                title = stringResource(R.string.keys_access_server_title),
                body = stringResource(R.string.keys_access_server_body),
                highlighted = focusTarget == KeysAccessFocusTarget.SERVER,
                modifier = Modifier
                    .bringIntoViewRequester(serverRequester)
                    .testTag(KeysAndAccessTestTags.SERVER_BLOCK)
            )
        }

        // Main rule banner
        Surface(
            color = colors.primaryContainer,
            shape = RoundedCornerShape(KapsulaDimens.cornerMedium),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(KeysAndAccessTestTags.MAIN_RULE)
        ) {
            Row(
                modifier = Modifier.padding(KapsulaDimens.space3),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
            ) {
                Icon(
                    imageVector = Icons.Default.Shield,
                    contentDescription = null,
                    tint = colors.onPrimaryContainer,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(20.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(KapsulaDimens.space1)) {
                    Text(
                        text = stringResource(R.string.keys_access_main_rule_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onPrimaryContainer
                    )
                    Text(
                        text = stringResource(R.string.keys_access_main_rule_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onPrimaryContainer
                    )
                }
            }
        }

        Spacer(Modifier.height(KapsulaDimens.space4))
    }
}

@Composable
private fun KeysAccessCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accentColor: Color,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(KapsulaDimens.cornerMedium)
    val bgColor = if (highlighted) {
        colors.primaryContainer.copy(alpha = 0.25f)
    } else {
        colors.surfaceContainerLow
    }
    val borderColor = if (highlighted) colors.primary else colors.outlineVariant
    val borderWidth = if (highlighted) 1.5.dp else KapsulaDimens.hairline

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(shape)
            .background(bgColor)
            .border(borderWidth, borderColor, shape)
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .fillMaxHeight()
                .background(accentColor)
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(KapsulaDimens.space3),
            verticalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(KapsulaDimens.cornerSmall))
                        .background(accentColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = accentColor
                    )
                }
            }
            content()
        }
    }
}

@Composable
private fun RequirementBulletRow(
    icon: ImageVector,
    tint: Color,
    text: String
) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(16.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun SyncRoleSubCard(
    icon: ImageVector,
    title: String,
    body: String,
    highlighted: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(KapsulaDimens.cornerSmall)
    val bgColor = if (highlighted) {
        colors.primaryContainer.copy(alpha = 0.55f)
    } else {
        colors.surfaceContainer
    }
    val borderColor = if (highlighted) colors.primary else colors.outlineVariant
    val borderWidth = if (highlighted) 1.5.dp else KapsulaDimens.hairline

    Surface(
        color = bgColor,
        shape = shape,
        modifier = modifier
            .fillMaxWidth()
            .border(borderWidth, borderColor, shape)
    ) {
        Row(
            modifier = Modifier.padding(KapsulaDimens.space2),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (highlighted) colors.primary else colors.tertiary,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(18.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (highlighted) colors.onSurface else colors.onSurfaceVariant
                )
            }
        }
    }
}
