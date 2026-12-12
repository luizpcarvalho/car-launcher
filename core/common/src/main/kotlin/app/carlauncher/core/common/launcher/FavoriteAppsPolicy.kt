package app.carlauncher.core.common.launcher

/** Pure rules for the small favorites dock. */
object FavoriteAppsPolicy {
    const val MAX_FAVORITES = 4

    fun canAdd(currentCount: Int): Boolean = currentCount < MAX_FAVORITES

    fun move(
        keys: List<String>,
        key: String,
        up: Boolean,
    ): List<String> {
        val current = keys.indexOf(key)
        val target = current + if (up) -1 else 1
        if (current !in keys.indices || target !in keys.indices) return keys
        return keys.toMutableList().apply { add(target, removeAt(current)) }
    }
}
