package app.kapsula.ui

/**
 * Immutable snapshot of the editable document state in [EditorScreen].
 */
internal data class EditorSnapshot(
    val title: String,
    val blocks: List<MdBlock>,
    val linkDefs: List<MdLinkDef> = emptyList()
)

internal fun MdBlock.hasSameContent(other: MdBlock): Boolean {
    if (kind != other.kind ||
        text != other.text ||
        checked != other.checked ||
        number != other.number ||
        numberStyle != other.numberStyle ||
        language != other.language ||
        imageAlt != other.imageAlt ||
        imageId != other.imageId ||
        table != other.table ||
        code != other.code
    ) {
        return false
    }
    if (items.size != other.items.size) return false
    for (i in items.indices) {
        if (items[i].text != other.items[i].text ||
            items[i].checked != other.items[i].checked ||
            items[i].level != other.items[i].level
        ) {
            return false
        }
    }
    return true
}

internal fun EditorSnapshot.hasSameContent(other: EditorSnapshot): Boolean {
    if (title != other.title) return false
    if (linkDefs != other.linkDefs) return false
    if (blocks.size != other.blocks.size) return false
    for (i in blocks.indices) {
        if (!blocks[i].hasSameContent(other.blocks[i])) return false
    }
    return true
}

/**
 * Bounded in-memory undo stack for a single editor session (forgotten when leaving the note).
 *
 * Keeps up to [maxEntries] undo steps (default 10). Consecutive text edits sharing the same
 * non-null [groupKey] within [coalesceWindowMs] are merged into one undo step so typing a
 * word or phrase reverts cleanly instead of overflowing the 10-step limit on single characters.
 * Discrete structural actions pass `groupKey = null` and always create a new undo step.
 */
internal class EditorUndoHistory(
    val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    val coalesceWindowMs: Long = DEFAULT_COALESCE_WINDOW_MS
) {
    init {
        require(maxEntries > 0) { "maxEntries must be positive" }
        require(coalesceWindowMs >= 0L) { "coalesceWindowMs must be non-negative" }
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 10
        const val DEFAULT_COALESCE_WINDOW_MS = 1000L
    }

    private val stack = ArrayDeque<EditorSnapshot>()
    private var current: EditorSnapshot? = null
    private var lastGroupKey: String? = null
    private var lastEditTimeMs: Long = Long.MIN_VALUE

    val size: Int get() = stack.size
    val canUndo: Boolean get() = stack.isNotEmpty()

    fun reset(baseline: EditorSnapshot? = null) {
        stack.clear()
        current = baseline
        lastGroupKey = null
        lastEditTimeMs = Long.MIN_VALUE
    }

    fun record(
        nextSnapshot: EditorSnapshot,
        groupKey: String? = null,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val prev = current
        if (prev == null) {
            current = nextSnapshot
            return
        }
        if (prev.hasSameContent(nextSnapshot)) {
            return
        }

        val elapsed = nowMs - lastEditTimeMs
        val canCoalesce = groupKey != null &&
            groupKey == lastGroupKey &&
            lastEditTimeMs != Long.MIN_VALUE &&
            elapsed in 0L..coalesceWindowMs

        if (!canCoalesce) {
            if (stack.size >= maxEntries) {
                stack.removeFirst()
            }
            stack.addLast(prev)
        }

        current = nextSnapshot
        lastGroupKey = groupKey
        lastEditTimeMs = if (groupKey != null) nowMs else Long.MIN_VALUE
    }

    fun undo(): EditorSnapshot? {
        if (stack.isEmpty()) return null
        val restored = stack.removeLast()
        current = restored
        lastGroupKey = null
        lastEditTimeMs = Long.MIN_VALUE
        return restored
    }
}
