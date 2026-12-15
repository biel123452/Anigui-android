package moe.twicestans.anigui.android.tv

internal data class TvQueueItem(val title: String, val remotePath: String)
internal data class TvQueue(val items: List<TvQueueItem>, val index: Int) {
    val next: TvQueueItem? get() = items.getOrNull(index + 1)
    fun advance(): TvQueue = copy(index = index + 1)
}

internal data class TvSelection(val title: String, val url: String, val cookie: String = "", val queue: TvQueue? = null)
