package com.shyan.dreamin.service

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource

private fun Throwable.causes(): Sequence<Throwable> = generateSequence(this) { it.cause }.take(MAX_CAUSES)

/** The server's answer behind this failure, when there was one. */
@OptIn(UnstableApi::class)
internal fun Throwable.httpStatus(): Int? =
    causes().filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()?.responseCode

/** The link that failed, when the failure came from loading one. */
@OptIn(UnstableApi::class)
internal fun Throwable.failedUrl(): String? =
    causes().filterIsInstance<HttpDataSource.HttpDataSourceException>().firstOrNull()?.dataSpec?.uri?.toString()

private const val MAX_CAUSES = 8
