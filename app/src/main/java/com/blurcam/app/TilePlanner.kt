package com.blurcam.app

/** Plans overlapping tiles so no edge strip is left unexamined. */
object TilePlanner {
    fun starts(length: Int, tileSize: Int, overlap: Int): List<Int> {
        require(length > 0) { "length must be positive" }
        require(tileSize > 0) { "tileSize must be positive" }
        require(overlap in 0 until tileSize) { "overlap must be smaller than tileSize" }
        if (length <= tileSize) return listOf(0)

        val stride = (tileSize - overlap).coerceAtLeast(1)
        val result = ArrayList<Int>()
        var position = 0
        while (position + tileSize < length) {
            result += position
            position += stride
        }
        val finalStart = length - tileSize
        if (result.lastOrNull() != finalStart) result += finalStart
        return result.distinct()
    }
}
