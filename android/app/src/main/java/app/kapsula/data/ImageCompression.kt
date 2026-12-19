package app.kapsula.data

const val MAX_IMAGE_DIMENSION_PX = 2048
const val MAX_TARGET_IMAGE_BYTES = 2 * 1024 * 1024 // 2 MB
const val INITIAL_JPEG_QUALITY = 85
const val MIN_JPEG_QUALITY = 70
const val JPEG_QUALITY_STEP = 5

/**
 * Computes target (width, height) so the longest side does not exceed [maxDimension],
 * preserving aspect ratio. Returns original dimensions if already within bounds.
 */
fun computeScaledDimensions(
    width: Int,
    height: Int,
    maxDimension: Int = MAX_IMAGE_DIMENSION_PX
): Pair<Int, Int> {
    if (width <= 0 || height <= 0 || maxDimension <= 0) return width to height
    val longest = maxOf(width, height)
    if (longest <= maxDimension) return width to height
    return if (width >= height) {
        val scaledHeight = ((height.toLong() * maxDimension) / width).toInt().coerceAtLeast(1)
        maxDimension to scaledHeight
    } else {
        val scaledWidth = ((width.toLong() * maxDimension) / height).toInt().coerceAtLeast(1)
        scaledWidth to maxDimension
    }
}

/**
 * Returns the descending sequence of JPEG qualities to try, starting at [initialQuality]
 * and stepping down by [step] down to [minQuality].
 */
fun jpegQualitySchedule(
    initialQuality: Int = INITIAL_JPEG_QUALITY,
    minQuality: Int = MIN_JPEG_QUALITY,
    step: Int = JPEG_QUALITY_STEP
): List<Int> {
    if (step <= 0 || initialQuality <= minQuality) return listOf(initialQuality.coerceIn(1, 100))
    val result = mutableListOf<Int>()
    var q = initialQuality.coerceIn(1, 100)
    val floor = minQuality.coerceIn(1, q)
    while (q > floor) {
        result.add(q)
        q -= step
    }
    if (result.lastOrNull() != floor) {
        result.add(floor)
    }
    return result
}

/**
 * Compresses an image using [compressAtQuality] along [qualities], stopping as soon as
 * the output is non-empty and at most [maxBytes]. If even the lowest quality exceeds
 * [maxBytes], returns that lowest-quality result.
 */
fun compressWithQualitySteps(
    maxBytes: Int = MAX_TARGET_IMAGE_BYTES,
    qualities: List<Int> = jpegQualitySchedule(),
    compressAtQuality: (Int) -> ByteArray
): ByteArray {
    var lastBytes = ByteArray(0)
    for (quality in qualities) {
        val attempt = compressAtQuality(quality)
        if (attempt.isNotEmpty()) {
            lastBytes = attempt
            if (attempt.size <= maxBytes) {
                return attempt
            }
        }
    }
    return lastBytes
}
