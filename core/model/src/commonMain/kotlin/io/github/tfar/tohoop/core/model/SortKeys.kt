package io.github.tfar.tohoop.core.model

/**
 * Sort keys for manual order (ADR-0002: fractional index strings). Keys compare as plain
 * strings. A new key after the last one never changes other keys, so two devices that
 * append at the same time do not conflict. Equal keys sort by id.
 */
public object SortKeys {
    private const val FIRST = 'n'
    private const val LAST = 'z'
    private const val MIN = 'a'

    /** A key that sorts after [key], or the first key if [key] is null or empty. */
    public fun after(key: String?): String {
        val current = key?.filter { it in MIN..LAST }.orEmpty()
        val last = current.lastOrNull()
        return when {
            last == null -> FIRST.toString()
            last < LAST -> current.dropLast(1) + (last + 1)
            else -> current + FIRST
        }
    }

    /** A key after every key in [keys]. */
    public fun afterAll(keys: Collection<String>): String = after(keys.maxOrNull())

    /**
     * A key that sorts after [lower] and before [upper] (null: no bound), for moving an item
     * between two others. Null if no such key exists, for example below "a"; then the caller
     * gives the list new keys.
     */
    public fun between(
        lower: String?,
        upper: String?,
    ): String? =
        when {
            upper == null -> after(lower)
            lower.orEmpty() >= upper -> null
            else -> midKey(lower.orEmpty(), upper)
        }

    private fun midKey(
        low: String,
        upper: String,
    ): String? {
        val key = StringBuilder()
        var upperBound = true
        var result: String? = null
        var i = 0
        while (result == null && i < MAX_LENGTH) {
            val l = low.getOrNull(i) ?: BELOW
            val u = (if (upperBound) upper.getOrNull(i) else null) ?: ABOVE
            val mid = (l.code + u.code) / 2
            when {
                l == u -> {
                    key.append(l)
                }

                mid > l.code -> {
                    result = key.append(mid.toChar()).toString()
                }

                // Nothing sorts below "a".
                l == BELOW -> {
                    i = MAX_LENGTH
                }

                // Neighbors such as "c" and "d": keep "c", then any suffix sorts below "d".
                else -> {
                    key.append(l)
                    upperBound = false
                }
            }
            i++
        }
        return result
    }

    /** Fresh, evenly spread keys for [count] items, for a list where [between] found no key. */
    public fun spread(count: Int): List<String> = generateSequence(after(null), ::after).take(count).toList()

    private const val BELOW = MIN - 1
    private const val ABOVE = LAST + 1
    private const val MAX_LENGTH = 64
}
