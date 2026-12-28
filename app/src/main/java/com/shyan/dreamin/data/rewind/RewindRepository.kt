package com.shyan.dreamin.data.rewind

import android.content.Context
import com.shyan.dreamin.data.local.CoverColorEntity
import com.shyan.dreamin.data.local.PlayDetailsDao
import com.shyan.dreamin.data.local.dao.PlayHistoryDao
import com.shyan.dreamin.data.local.toSong
import com.shyan.dreamin.data.service.PaletteMemoryCache
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** The nights of the play history, and the colours to draw them in. */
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

    /** The colour of each cover that is known so far, by its address. */
    val coverColors: Flow<Map<String, Int>> = details.colors().map { all -> all.associate { it.artworkUrl to it.color } }.flowOn(Dispatchers.Default)

    /** Finds the colours of these covers that are not known yet, one after the other. */
    suspend fun findColors(context: Context, covers: List<String>) {
        val known = details.colors().first().mapTo(HashSet()) { it.artworkUrl }
        for (cover in covers.distinct()) {
            if (cover.isBlank() || cover in known) continue
            val triad = PaletteMemoryCache.extractPaletteTriad(context, cover)
            // The same object means that the cover could not be loaded, so it gets another try next time.
            if (triad !== PaletteMemoryCache.DEFAULT_TRIAD) details.saveColor(CoverColorEntity(cover, triad.dominant))
        }
    }
}
