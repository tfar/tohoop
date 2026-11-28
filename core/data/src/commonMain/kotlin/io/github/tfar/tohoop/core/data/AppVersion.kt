package io.github.tfar.tohoop.core.data

/** A release version `MAJOR.MINOR.PATCH` (ADR-0014). Tags have a leading `v`. */
public data class AppVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
) : Comparable<AppVersion> {
    override fun compareTo(other: AppVersion): Int =
        compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch })

    override fun toString(): String = "$major.$minor.$patch"

    public companion object {
        private val pattern = Regex("v?(\\d{1,4})\\.(\\d{1,4})\\.(\\d{1,4})")

        /** Parses `1.2.3` or `v1.2.3`. Null for anything else, also pre-release tags. */
        public fun parse(text: String): AppVersion? =
            pattern.matchEntire(text.trim())?.destructured?.let { (major, minor, patch) ->
                AppVersion(major.toInt(), minor.toInt(), patch.toInt())
            }
    }
}
