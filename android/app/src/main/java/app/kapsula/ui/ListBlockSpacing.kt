package app.kapsula.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal object ListBlockTestTags {
    const val BULLET_BLOCK = "list_block_bullet"
    const val NUMBERED_BLOCK = "list_block_numbered"
    const val CHECKLIST_BLOCK = "list_block_checklist"
}

internal object ListBlockDefaults {
    val ItemSpacing: Dp = 2.dp
    val DefaultBlockSpacing: Dp = KapsulaDimens.space2
    val SeparateListSpacing: Dp = KapsulaDimens.space4
    val ExtraSeparateListSpacing: Dp = SeparateListSpacing - DefaultBlockSpacing
}

internal fun areSeparateListBlocks(previous: MdBlock?, current: MdBlock): Boolean =
    previous != null && previous.isList && current.isList

internal fun computePreviewBlockSpacing(previous: MdBlock?, current: MdBlock): Dp =
    when {
        previous == null -> 0.dp
        areSeparateListBlocks(previous, current) -> ListBlockDefaults.SeparateListSpacing
        else -> ListBlockDefaults.DefaultBlockSpacing
    }

internal fun computeExtraSeparateListTopPadding(previous: MdBlock?, current: MdBlock): Dp =
    if (areSeparateListBlocks(previous, current)) {
        ListBlockDefaults.ExtraSeparateListSpacing
    } else {
        0.dp
    }
