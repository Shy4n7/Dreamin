package com.shyan.dreamin.data.model

/** Something that only the person can do for Dreamin. [key] is saved once they have seen it. */
sealed interface Need {
    val key: String

    data class Update(val version: String) : Need {
        override val key get() = "update_$version"
    }

    /** Android may close the app behind a dark screen to save battery. */
    data object RunInBackground : Need {
        override val key get() = "run_in_background"
    }
}

fun needsOf(updateVersion: String?, isBatteryLimited: Boolean): List<Need> = listOfNotNull(
    updateVersion?.let(Need::Update),
    if (isBatteryLimited) Need.RunInBackground else null
)

/**
 * Whether Home's cat gets its dot. The question about the background comes with the first song, so the
 * dot waits until it [wasAskedToRun].
 */
fun hasNews(needs: List<Need>, seen: Set<String>?, wasAskedToRun: Boolean): Boolean =
    seen != null && needs.any { it.key !in seen && (it != Need.RunInBackground || wasAskedToRun) }
