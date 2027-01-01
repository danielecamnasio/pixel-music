package com.zionhuang.music.playback

/** Immutable list of online tracks with a cursor. Contains no Android or network code. */
internal data class OnlineQueue<T>(
    val items: List<T>,
    val index: Int,
) {
    init {
        require(index in items.indices)
    }

    val current: T get() = items[index]
    val hasNext: Boolean get() = index < items.lastIndex
    val hasPrevious: Boolean get() = index > 0

    fun next(): OnlineQueue<T>? = if (hasNext) copy(index = index + 1) else null
    fun previous(): OnlineQueue<T>? = if (hasPrevious) copy(index = index - 1) else null
    fun append(more: List<T>): OnlineQueue<T> = copy(items = items + more)

    companion object {
        /**
         * Builds the queue from the tracks returned by the catalog.
         *
         * [playing] is the track already on screen, if any: it always remains the current one, even
         * when the catalog lists it at another position or not at all. Hidden tracks are left out,
         * except the one explicitly selected.
         */
        fun <T> from(
            items: List<T>,
            startIndex: Int,
            playing: T?,
            id: (T) -> String,
            isHidden: (T) -> Boolean = { false },
        ): OnlineQueue<T>? {
            val start = startIndex.coerceIn(0, items.lastIndex.coerceAtLeast(0))
            val selected = when {
                playing == null -> start
                items.getOrNull(start)?.let(id) == id(playing) -> start
                else -> items.indexOfFirst { id(it) == id(playing) }
            }
            if (selected !in items.indices) {
                // The track on screen is not in the list: keep it, followed by the others.
                return playing?.let { OnlineQueue(listOf(it) + items.filterNot(isHidden), 0) }
            }
            val visible = items.withIndex().filter { (i, item) -> i == selected || !isHidden(item) }
            return OnlineQueue(visible.map { it.value }, visible.indexOfFirst { it.index == selected })
        }
    }
}
