package app.kapsula.ui

/** Action resolved when a horizontally swiped list row is released. */
enum class SwipeAction { NONE, FAVORITE, DELETE }

/** Geometry of the swipe strip as fractions of the row width. */
object SwipeMetrics {
    const val FAVORITE_ZONE_FRACTION = 0.22f
    const val DELETE_ZONE_FRACTION = 0.28f
    const val FAVORITE_THRESHOLD_FRACTION = 0.16f
    const val DELETE_THRESHOLD_FRACTION = 0.40f
    const val FOLDER_DELETE_THRESHOLD_FRACTION = 0.40f

    /** Total drag distance (px) that exposes the whole strip. */
    fun maxSwipePx(rowWidthPx: Float, allowFavorite: Boolean): Float {
        val fraction = if (allowFavorite) {
            FAVORITE_ZONE_FRACTION + DELETE_ZONE_FRACTION
        } else {
            DELETE_ZONE_FRACTION + 0.22f
        }
        return rowWidthPx * fraction
    }

    /**
     * Maps a release offset (negative = swiped left) to the action that should run.
     * A short swipe lands on the favorite zone; a long swipe (~half the row) reaches
     * the delete zone.
     */
    fun resolveAction(offsetXPx: Float, rowWidthPx: Float, allowFavorite: Boolean): SwipeAction {
        if (rowWidthPx <= 0f || offsetXPx >= 0f) return SwipeAction.NONE
        val reveal = -offsetXPx
        if (allowFavorite) {
            if (reveal >= rowWidthPx * DELETE_THRESHOLD_FRACTION) return SwipeAction.DELETE
            if (reveal >= rowWidthPx * FAVORITE_THRESHOLD_FRACTION) return SwipeAction.FAVORITE
            return SwipeAction.NONE
        }
        if (reveal >= rowWidthPx * FOLDER_DELETE_THRESHOLD_FRACTION) return SwipeAction.DELETE
        return SwipeAction.NONE
    }
}
