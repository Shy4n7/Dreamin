package com.shyan.dreamin.service

import com.shyan.dreamin.data.service.JioSaavnStreams

/**
 * Whether a playback failure means the file behind [url] should be given up for another version,
 * rather than loaded again. [errorCode] is a Media3 PlaybackException code and [httpStatus] the
 * server's answer when there was one.
 *
 * A dropped connection says nothing about the file, so it never counts. A link with a signature can
 * simply have expired, so it gets one fresh lookup ([alreadyRetried]) before the file is blamed.
 */
internal fun shouldGiveUpOnFile(errorCode: Int, httpStatus: Int?, url: String, alreadyRetried: Boolean): Boolean {
    if (alreadyRetried) return errorCode in FIRST_FILE_ERROR..LAST_FILE_ERROR
    if (url.contains('?')) return false
    return when (errorCode) {
        BAD_HTTP_STATUS -> httpStatus in JioSaavnStreams.MISSING_FILE_STATUSES
        INVALID_CONTENT_TYPE, CONTAINER_MALFORMED, CONTAINER_UNSUPPORTED -> true
        else -> false
    }
}

// PlaybackException.ERROR_CODE_*: 2003 to 4999 covers server answers, parsing and decoding.
// 2000 to 2002 are connection problems, and 5000 up is the phone's audio output.
private const val FIRST_FILE_ERROR = 2003
private const val LAST_FILE_ERROR = 4999
private const val INVALID_CONTENT_TYPE = 2003
private const val BAD_HTTP_STATUS = 2004
private const val CONTAINER_MALFORMED = 3001
private const val CONTAINER_UNSUPPORTED = 3003
