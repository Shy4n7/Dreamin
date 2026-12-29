package com.shyan.dreamin.viewmodel

/** Whether this is a new install: never updated, and with nothing of someone's own in it. */
internal suspend fun isNewInstall(
    firstInstalled: Long,
    lastUpdated: Long,
    hasUsedApp: Boolean,
    hasMusic: suspend () -> Boolean
): Boolean = firstInstalled == lastUpdated && !hasUsedApp && !hasMusic()
