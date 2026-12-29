package com.shyan.dreamin.data.rewind

import com.shyan.dreamin.data.local.PlayDetailsDao
import com.shyan.dreamin.data.local.dao.PlayHistoryDao
import com.shyan.dreamin.data.local.toSong
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn

/** The nights of the play history. */
class RewindRepository(private val history: PlayHistoryDao, private val details: PlayDetailsDao) {

    val nights: Flow<List<Night>> = combine(history.getAll(), details.details()) { rows, saved ->
        val detailOf = saved.associateBy { it.historyId }
        nightsIn(
            rows.map { row ->
                // The number alone is not enough: a rebuilt history counts from one again.
                val detail = detailOf[row.id]?.takeIf { it.startedAt == row.playedAt }
                SavedPlay(row.toSong(), row.playedAt, detail?.heardMs)
            },
            ZoneId.systemDefault()
        )
    }.flowOn(Dispatchers.Default)
}
