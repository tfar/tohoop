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
}
