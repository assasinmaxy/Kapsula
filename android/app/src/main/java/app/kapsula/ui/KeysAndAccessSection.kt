package app.kapsula.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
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

internal data class KeysAccessColors(
    val screenBg: Color,
    val cardBg: Color,
    val cardInnerBg: Color,
    val border: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val textBody: Color,
    val appAccent: Color,
    val appBadgeBg: Color,
    val appPillBg: Color,
    val dbAccent: Color,
    val dbBadgeBg: Color,
    val dbPillBg: Color,
    val syncAccent: Color,
    val syncBadgeBg: Color,
    val syncPillBg: Color,
    val serverAccent: Color,
    val serverBadgeBg: Color,
    val serverPillBg: Color,
    val warningAccent: Color,
    val warningBg: Color,
    val warningText: Color,
    val warningBody: Color,
    val ruleBg: Color,
    val ruleBorder: Color,
    val ruleTitle: Color
)

private val DarkKeysAccessColors = KeysAccessColors(
    screenBg = Color(0xFF0B1220),
    cardBg = Color(0xFF131D30),
    cardInnerBg = Color(0xFF0E1626),
    border = Color(0xFF24324A),
    textPrimary = Color(0xFFF1F5F9),
    textMuted = Color(0xFF94A3B8),
    textBody = Color(0xFFCBD5E1),
    appAccent = Color(0xFF38BDF8),
    appBadgeBg = Color(0xFF12263A),
    appPillBg = Color(0xFF0E2033),
    dbAccent = Color(0xFF19E3B1),
    dbBadgeBg = Color(0xFF0D2D2A),
    dbPillBg = Color(0xFF0A2220),
    syncAccent = Color(0xFFA78BFA),
    syncBadgeBg = Color(0xFF231B3A),
    syncPillBg = Color(0xFF1A142B),
    serverAccent = Color(0xFFFBBF24),
    serverBadgeBg = Color(0xFF332610),
    serverPillBg = Color(0xFF241B0B),
    warningAccent = Color(0xFFF87171),
    warningBg = Color(0xFF2A1618),
    warningText = Color(0xFFFCA5A5),
    warningBody = Color(0xFFFECACA),
    ruleBg = Color(0xFF0F2A27),
    ruleBorder = Color(0xFF19E3B1),
    ruleTitle = Color(0xFF19E3B1)
)

private val LightKeysAccessColors = KeysAccessColors(
    screenBg = Color(0xFFF4F7FB),
    cardBg = Color(0xFFFFFFFF),
    cardInnerBg = Color(0xFFF8FAFC),
    border = Color(0xFFD5DFEC),
    textPrimary = Color(0xFF0F172A),
    textMuted = Color(0xFF475569),
    textBody = Color(0xFF334155),
    appAccent = Color(0xFF0284C7),
    appBadgeBg = Color(0xFFE0F2FE),
    appPillBg = Color(0xFFF0F9FF),
    dbAccent = Color(0xFF0D9488),
    dbBadgeBg = Color(0xFFCCFBF1),
    dbPillBg = Color(0xFFF0FDFA),
    syncAccent = Color(0xFF7C3AED),
    syncBadgeBg = Color(0xFFEDE9FE),
    syncPillBg = Color(0xFFF5F3FF),
    serverAccent = Color(0xFFB45309),
    serverBadgeBg = Color(0xFFFEF3C7),
    serverPillBg = Color(0xFFFFFBEB),
    warningAccent = Color(0xFFDC2626),
    warningBg = Color(0xFFFEF2F2),
    warningText = Color(0xFFB91C1C),
    warningBody = Color(0xFF7F1D1D),
    ruleBg = Color(0xFFECFAF7),
    ruleBorder = Color(0xFF0D9488),
    ruleTitle = Color(0xFF0F766E)
)

@Composable
internal fun KeysAccessPalette(
    darkTheme: Boolean = LocalKapsulaDarkTheme.current
): KeysAccessColors = if (darkTheme) DarkKeysAccessColors else LightKeysAccessColors

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun KeysAndAccessSection(
    focusTarget: KeysAccessFocusTarget? = null,
    modifier: Modifier = Modifier
) {
    val palette = KeysAccessPalette()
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

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(palette.screenBg)
    ) {
        val sideBySideSync = maxWidth >= 340.dp && LocalDensity.current.fontScale <= 1.25f

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = KapsulaDimens.space3)
                .testTag(KeysAndAccessTestTags.SCREEN),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Spacer(Modifier.height(KapsulaDimens.space1))

            Text(
                text = stringResource(R.string.keys_access_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textMuted
            )

            // Card 1: App (this phone only)
            KeysAccessCard(
                stepNumber = "1.",
                icon = Icons.Default.PhoneAndroid,
                title = stringResource(R.string.keys_access_app_title),
                subtitle = stringResource(R.string.keys_access_app_subtitle),
                accentColor = palette.appAccent,
                badgeBg = palette.appBadgeBg,
                palette = palette,
                highlighted = focusTarget == KeysAccessFocusTarget.APP,
                modifier = Modifier
                    .bringIntoViewRequester(appRequester)
                    .testTag(KeysAndAccessTestTags.CARD_APP)
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SecretPill(
                        text = stringResource(R.string.keys_access_pill_pin),
                        bgColor = palette.appPillBg,
                        borderColor = palette.appAccent.copy(alpha = 0.45f),
                        textColor = palette.appAccent,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    FlowArrowIcon(
                        color = palette.textMuted,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    SecretPill(
                        text = stringResource(R.string.keys_access_pill_unlock),
                        bgColor = palette.appBadgeBg,
                        borderColor = palette.appAccent,
                        textColor = palette.textPrimary,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                }

                Text(
                    text = stringResource(R.string.keys_access_app_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textBody
                )

                Surface(
                    color = palette.cardInnerBg,
                    shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.keys_access_app_forgot),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textMuted,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            DownwardConnectorArrow(color = palette.textMuted)

            // Card 2: Database (your notes)
            KeysAccessCard(
                stepNumber = "2.",
                icon = Icons.Default.Key,
                title = stringResource(R.string.keys_access_db_title),
                subtitle = stringResource(R.string.keys_access_db_subtitle),
                accentColor = palette.dbAccent,
                badgeBg = palette.dbBadgeBg,
                palette = palette,
                emphasizedBorderColor = palette.dbAccent,
                emphasizedBorderWidth = 2.dp,
                highlighted = focusTarget == KeysAccessFocusTarget.DATABASE,
                modifier = Modifier
                    .bringIntoViewRequester(databaseRequester)
                    .testTag(KeysAndAccessTestTags.CARD_DATABASE)
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SecretPill(
                        text = stringResource(R.string.keys_access_pill_vault_key),
                        bgColor = palette.dbPillBg,
                        borderColor = palette.dbAccent.copy(alpha = 0.45f),
                        textColor = palette.dbAccent,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    FlowOperatorText(
                        symbol = "+",
                        color = palette.textMuted,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    SecretPill(
                        text = stringResource(R.string.keys_access_pill_vault_password),
                        bgColor = palette.dbPillBg,
                        borderColor = palette.dbAccent.copy(alpha = 0.45f),
                        textColor = palette.dbAccent,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    FlowArrowIcon(
                        color = palette.textMuted,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    SecretPill(
                        text = stringResource(R.string.keys_access_pill_notes),
                        bgColor = palette.dbBadgeBg,
                        borderColor = palette.dbAccent,
                        textColor = palette.textPrimary,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                }

                Text(
                    text = stringResource(R.string.keys_access_db_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textBody
                )

                Surface(
                    color = palette.cardInnerBg,
                    shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(KeysAndAccessTestTags.DECRYPT_REQUIREMENTS)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.keys_access_db_req_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.dbAccent
                        )
                        RequirementNumberRow(
                            number = "1.",
                            numberColor = palette.dbAccent,
                            text = stringResource(R.string.keys_access_db_req_archive),
                            textColor = palette.textBody
                        )
                        RequirementNumberRow(
                            number = "2.",
                            numberColor = palette.dbAccent,
                            text = stringResource(R.string.keys_access_db_req_key),
                            textColor = palette.textBody
                        )
                        RequirementNumberRow(
                            number = "3.",
                            numberColor = palette.dbAccent,
                            text = stringResource(R.string.keys_access_db_req_password),
                            textColor = palette.textBody
                        )
                        HorizontalDivider(
                            color = palette.border,
                            thickness = 1.dp
                        )
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Cancel,
                                contentDescription = null,
                                tint = palette.warningAccent,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(16.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(R.string.keys_access_db_not_needed_title),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.warningText
                                )
                                Text(
                                    text = stringResource(R.string.keys_access_db_not_needed_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.warningText
                                )
                            }
                        }
                    }
                }

                Surface(
                    color = palette.warningBg,
                    shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                    border = BorderStroke(1.dp, palette.warningAccent),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = palette.warningAccent,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.keys_access_db_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.warningBody
                        )
                    }
                }
            }

            DownwardConnectorArrow(color = palette.textMuted)

            // Card 3: Sync (choose one or both)
            KeysAccessCard(
                stepNumber = "3.",
                icon = Icons.Default.Sync,
                title = stringResource(R.string.keys_access_sync_title),
                subtitle = stringResource(R.string.keys_access_sync_subtitle),
                accentColor = palette.syncAccent,
                badgeBg = palette.syncBadgeBg,
                palette = palette,
                highlighted = focusTarget == KeysAccessFocusTarget.CLOUD ||
                    focusTarget == KeysAccessFocusTarget.SERVER,
                modifier = Modifier.testTag(KeysAndAccessTestTags.CARD_SYNC)
            ) {
                if (sideBySideSync) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SyncRoleSubCard(
                            icon = Icons.Default.Cloud,
                            badgeTitle = stringResource(R.string.keys_access_cloud_title),
                            pillText = stringResource(R.string.keys_access_pill_cloud_auth),
                            body = stringResource(R.string.keys_access_cloud_body),
                            accentColor = palette.syncAccent,
                            badgeBg = palette.syncBadgeBg,
                            pillBg = palette.syncPillBg,
                            baseBg = palette.cardInnerBg,
                            bodyColor = palette.textBody,
                            highlighted = focusTarget == KeysAccessFocusTarget.CLOUD,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .bringIntoViewRequester(cloudRequester)
                                .testTag(KeysAndAccessTestTags.CLOUD_BLOCK)
                        )
                        SyncRoleSubCard(
                            icon = Icons.Default.Dns,
                            badgeTitle = stringResource(R.string.keys_access_server_title),
                            pillText = stringResource(R.string.keys_access_pill_server_token),
                            body = stringResource(R.string.keys_access_server_body),
                            accentColor = palette.serverAccent,
                            badgeBg = palette.serverBadgeBg,
                            pillBg = palette.serverPillBg,
                            baseBg = palette.cardInnerBg,
                            bodyColor = palette.textBody,
                            highlighted = focusTarget == KeysAccessFocusTarget.SERVER,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .bringIntoViewRequester(serverRequester)
                                .testTag(KeysAndAccessTestTags.SERVER_BLOCK)
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SyncRoleSubCard(
                            icon = Icons.Default.Cloud,
                            badgeTitle = stringResource(R.string.keys_access_cloud_title),
                            pillText = stringResource(R.string.keys_access_pill_cloud_auth),
                            body = stringResource(R.string.keys_access_cloud_body),
                            accentColor = palette.syncAccent,
                            badgeBg = palette.syncBadgeBg,
                            pillBg = palette.syncPillBg,
                            baseBg = palette.cardInnerBg,
                            bodyColor = palette.textBody,
                            highlighted = focusTarget == KeysAccessFocusTarget.CLOUD,
                            modifier = Modifier
                                .fillMaxWidth()
                                .bringIntoViewRequester(cloudRequester)
                                .testTag(KeysAndAccessTestTags.CLOUD_BLOCK)
                        )
                        SyncRoleSubCard(
                            icon = Icons.Default.Dns,
                            badgeTitle = stringResource(R.string.keys_access_server_title),
                            pillText = stringResource(R.string.keys_access_pill_server_token),
                            body = stringResource(R.string.keys_access_server_body),
                            accentColor = palette.serverAccent,
                            badgeBg = palette.serverBadgeBg,
                            pillBg = palette.serverPillBg,
                            baseBg = palette.cardInnerBg,
                            bodyColor = palette.textBody,
                            highlighted = focusTarget == KeysAccessFocusTarget.SERVER,
                            modifier = Modifier
                                .fillMaxWidth()
                                .bringIntoViewRequester(serverRequester)
                                .testTag(KeysAndAccessTestTags.SERVER_BLOCK)
                        )
                    }
                }
            }

            Spacer(Modifier.height(2.dp))

            // Main rule banner
            Surface(
                color = palette.ruleBg,
                shape = RoundedCornerShape(KapsulaDimens.cornerMedium),
                border = BorderStroke(1.5.dp, palette.ruleBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(KeysAndAccessTestTags.MAIN_RULE)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = palette.ruleTitle,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(20.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.keys_access_main_rule_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = palette.ruleTitle
                        )
                        Text(
                            text = stringResource(R.string.keys_access_main_rule_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textBody
                        )
                    }
                }
            }

            Spacer(Modifier.height(KapsulaDimens.space4))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeysAccessCard(
    stepNumber: String,
    icon: ImageVector,
    title: String,
    subtitle: String,
    accentColor: Color,
    badgeBg: Color,
    palette: KeysAccessColors,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
    emphasizedBorderColor: Color = palette.border,
    emphasizedBorderWidth: Dp = 1.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(KapsulaDimens.cornerMedium)
    val bgColor = if (highlighted) {
        lerp(palette.cardBg, badgeBg, 0.35f)
    } else {
        palette.cardBg
    }
    val borderColor = if (highlighted) accentColor else emphasizedBorderColor
    val borderWidth = if (highlighted) {
        if (emphasizedBorderWidth > 2.dp) emphasizedBorderWidth else 2.dp
    } else {
        emphasizedBorderWidth
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bgColor)
            .drawBehind {
                drawRect(
                    color = accentColor,
                    topLeft = Offset.Zero,
                    size = Size(4.dp.toPx(), size.height)
                )
            }
            .border(borderWidth, borderColor, shape)
            .padding(start = 18.dp, top = 14.dp, end = 14.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                color = badgeBg,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                modifier = Modifier.align(Alignment.CenterVertically)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stepNumber,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = accentColor
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = accentColor,
                        softWrap = true
                    )
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = palette.textMuted,
                softWrap = true,
                modifier = Modifier.align(Alignment.CenterVertically)
            )
        }
        content()
    }
}

@Composable
private fun SecretPill(
    text: String,
    bgColor: Color,
    borderColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = bgColor,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold
            ),
            color = textColor,
            softWrap = true,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun FlowOperatorText(
    symbol: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Text(
        text = symbol,
        style = MaterialTheme.typography.titleSmall.copy(
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold
        ),
        color = color,
        modifier = modifier
    )
}

@Composable
private fun FlowArrowIcon(
    color: Color,
    modifier: Modifier = Modifier
) {
    Icon(
        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
        contentDescription = null,
        tint = color,
        modifier = modifier.size(15.dp)
    )
}

@Composable
private fun DownwardConnectorArrow(
    color: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .width(24.dp)
                .height(28.dp)
        ) {
            val cx = size.width / 2f
            val topY = 2.dp.toPx()
            val bottomY = size.height - 3.dp.toPx()
            val headSpan = 5.dp.toPx()
            val headHeight = 6.dp.toPx()
            val stroke = 2.dp.toPx()

            drawLine(
                color = color,
                start = Offset(cx, topY),
                end = Offset(cx, bottomY),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
            drawLine(
                color = color,
                start = Offset(cx - headSpan, bottomY - headHeight),
                end = Offset(cx, bottomY),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
            drawLine(
                color = color,
                start = Offset(cx + headSpan, bottomY - headHeight),
                end = Offset(cx, bottomY),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun RequirementNumberRow(
    number: String,
    numberColor: Color,
    text: String,
    textColor: Color
) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = number,
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            ),
            color = numberColor
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = textColor,
            softWrap = true
        )
    }
}

@Composable
private fun SyncRoleSubCard(
    icon: ImageVector,
    badgeTitle: String,
    pillText: String,
    body: String,
    accentColor: Color,
    badgeBg: Color,
    pillBg: Color,
    baseBg: Color,
    bodyColor: Color,
    highlighted: Boolean,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(10.dp)
    val bgColor = if (highlighted) {
        lerp(baseBg, badgeBg, 0.5f)
    } else {
        baseBg
    }
    val borderColor = if (highlighted) accentColor else accentColor.copy(alpha = 0.55f)
    val borderWidth = if (highlighted) 2.dp else 1.dp

    Surface(
        color = bgColor,
        shape = shape,
        border = BorderStroke(borderWidth, borderColor),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                color = badgeBg,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = badgeTitle,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = accentColor,
                        softWrap = true
                    )
                }
            }

            SecretPill(
                text = pillText,
                bgColor = pillBg,
                borderColor = accentColor.copy(alpha = 0.45f),
                textColor = accentColor
            )

            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = bodyColor,
                softWrap = true
            )
        }
    }
}
