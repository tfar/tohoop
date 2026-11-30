package io.github.tfar.tohoop.core.model

/** The pattern of a shared folder's mark (ADR-0032). [wire] is the value in `tohoop.json`. */
public enum class FolderPattern(
    public val wire: String,
) {
    SOLID("solid"),
    STRIPES("stripes"),
    DOTS("dots"),
    WAVES("waves"),
    CHECKS("checks"),
    ZIGZAG("zigzag"),
    ;

    public companion object {
        /** The pattern of [wire], or null for unknown values from newer apps. */
        public fun fromWire(wire: String?): FolderPattern? = entries.firstOrNull { it.wire == wire }
    }
}

/** How a shared folder is marked in the merged overview: a color and a pattern (ADR-0032). */
public data class FolderLook(
    val color: ColorToken,
    val pattern: FolderPattern,
)

/** Looks for folders that have none, so that each folder looks different. Pure. */
public object FolderLooks {
    /** Folder colors in the order they are given: neighbors contrast well. Keys of the list palette. */
    public val COLORS: List<ColorToken> =
        listOf("teal", "orange", "purple", "blue", "pink", "green", "red", "yellow", "grey").map(::ColorToken)

    /**
     * The look of each folder, in folder order. A chosen look stays. A folder without one gets
     * the first candidate whose color and pattern no other folder uses; if there is none, the
     * first one with an unused color; else the first look that no folder has yet.
     */
    public fun resolve(chosen: List<FolderLook?>): List<FolderLook> {
        val used = chosen.filterNotNull().toMutableList()
        return chosen.map { look ->
            look ?: pick(used).also { used += it }
        }
    }

    private fun pick(used: List<FolderLook>): FolderLook {
        val candidates = (0 until COLORS.size * FolderPattern.entries.size).map(::candidate)
        val colors = used.map { it.color }.toSet()
        val patterns = used.map { it.pattern }.toSet()
        return candidates.firstOrNull { it.color !in colors && it.pattern !in patterns }
            ?: candidates.firstOrNull { it.color !in colors }
            ?: candidates.firstOrNull { it !in used }
            ?: candidate(0)
    }

    /** Candidate [k]: colors and patterns both change from one candidate to the next. */
    private fun candidate(k: Int) =
        FolderLook(
            COLORS[k % COLORS.size],
            FolderPattern.entries[
                k %
                    FolderPattern.entries.size,
            ],
        )
}
