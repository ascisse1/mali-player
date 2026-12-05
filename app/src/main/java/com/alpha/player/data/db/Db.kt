package com.alpha.player.data.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase

object StreamType {
    const val LIVE = 0
    const val VOD = 1
    const val SERIES = 2

    /** Épisode de série : n'existe que dans l'historique (non stocké dans le catalogue). */
    const val EPISODE = 3
}

@Entity(tableName = "categories", primaryKeys = ["type", "id"])
data class CategoryEntity(
    val type: Int,
    val id: String,
    val name: String,
    val position: Int,
)

@Entity(
    tableName = "streams",
    primaryKeys = ["type", "id"],
    indices = [Index("type", "categoryId", "position"), Index("type", "position")],
)
data class StreamEntity(
    val type: Int,
    val id: Long,
    val name: String,
    val icon: String?,
    val categoryId: String,
    val position: Int,
    val epgChannelId: String?,
    /** Extension du conteneur (films) fournie par le serveur. */
    val ext: String?,
    /** URL complète pour les listes M3U ; null pour Xtream (l'URL est reconstruite à la lecture). */
    val directUrl: String?,
    val adult: Boolean,
    val rating: String?,
)

@Entity(tableName = "favorites", primaryKeys = ["type", "id"])
data class FavoriteEntity(val type: Int, val id: Long, val addedAt: Long)

@Entity(tableName = "locked_categories", primaryKeys = ["type", "id"])
data class LockedCategoryEntity(val type: Int, val id: String)

@Entity(tableName = "history", primaryKeys = ["type", "id"], indices = [Index("lastWatched")])
data class HistoryEntity(
    val type: Int,
    val id: Long,
    val name: String,
    val icon: String?,
    val ext: String?,
    val directUrl: String?,
    val positionMs: Long,
    val durationMs: Long,
    val lastWatched: Long,
)

@Entity(tableName = "epg", primaryKeys = ["streamId", "startMs"], indices = [Index("endMs")])
data class EpgEntity(
    val streamId: Long,
    val startMs: Long,
    val endMs: Long,
    val title: String,
    val description: String?,
)

@Dao
interface CatalogDao {
    // --- Catalogue -----------------------------------------------------------------------
    @Query("SELECT * FROM categories WHERE type = :type ORDER BY position")
    suspend fun categories(type: Int): List<CategoryEntity>

    // Variantes bloquantes : utilisées dans une transaction unique lors de la synchronisation.
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertCategoriesSync(list: List<CategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertStreamsSync(list: List<StreamEntity>)

    @Query("DELETE FROM categories WHERE type = :type")
    fun deleteCategoriesSync(type: Int)

    @Query("DELETE FROM streams WHERE type = :type")
    fun deleteStreamsSync(type: Int)

    @Query("SELECT COUNT(*) FROM streams WHERE type = :type")
    suspend fun count(type: Int): Int

    /** Page de catalogue : seules [limit] lignes sont chargées en mémoire à la fois. */
    @Query(
        "SELECT * FROM streams WHERE type = :type " +
            "AND (:cat = '' OR categoryId = :cat) " +
            "AND (:q = '' OR name LIKE '%' || :q || '%') " +
            "AND (:showAdult OR adult = 0) " +
            "ORDER BY position LIMIT :limit OFFSET :offset",
    )
    suspend fun page(type: Int, cat: String, q: String, showAdult: Boolean, limit: Int, offset: Int): List<StreamEntity>

    @Query("SELECT * FROM streams WHERE type = :type AND id = :id")
    suspend fun stream(type: Int, id: Long): StreamEntity?

    @Query(
        "SELECT * FROM streams WHERE type = :type AND categoryId = :cat AND position > :pos " +
            "AND (:showAdult OR adult = 0) ORDER BY position ASC LIMIT 1",
    )
    suspend fun next(type: Int, cat: String, pos: Int, showAdult: Boolean): StreamEntity?

    @Query(
        "SELECT * FROM streams WHERE type = :type AND categoryId = :cat AND position < :pos " +
            "AND (:showAdult OR adult = 0) ORDER BY position DESC LIMIT 1",
    )
    suspend fun previous(type: Int, cat: String, pos: Int, showAdult: Boolean): StreamEntity?

    @Query(
        "SELECT COUNT(*) FROM streams WHERE type = :type AND categoryId = :cat AND position < :pos " +
            "AND (:showAdult OR adult = 0)",
    )
    suspend fun indexInCategory(type: Int, cat: String, pos: Int, showAdult: Boolean): Int

    // --- Favoris -------------------------------------------------------------------------
    @Query(
        "SELECT s.* FROM streams s INNER JOIN favorites f ON f.type = s.type AND f.id = s.id " +
            "WHERE (:type < 0 OR s.type = :type) AND (:showAdult OR s.adult = 0) " +
            "ORDER BY f.addedAt DESC LIMIT :limit OFFSET :offset",
    )
    suspend fun favorites(type: Int, showAdult: Boolean, limit: Int, offset: Int): List<StreamEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE type = :type AND id = :id)")
    suspend fun isFavorite(type: Int, id: Long): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFavorite(f: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE type = :type AND id = :id")
    suspend fun deleteFavorite(type: Int, id: Long)

    @Query("DELETE FROM favorites")
    suspend fun clearFavorites()

    // --- Historique ----------------------------------------------------------------------
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHistory(h: HistoryEntity)

    @Query("SELECT * FROM history ORDER BY lastWatched DESC LIMIT :limit OFFSET :offset")
    suspend fun history(limit: Int, offset: Int): List<HistoryEntity>

    @Query("SELECT * FROM history WHERE type = :type AND id = :id")
    suspend fun historyItem(type: Int, id: Long): HistoryEntity?

    @Query("SELECT id FROM history WHERE type = 0 ORDER BY lastWatched DESC LIMIT :limit")
    suspend fun recentLive(limit: Int): List<Long>

    @Query("DELETE FROM history")
    suspend fun clearHistory()

    @Query("DELETE FROM history WHERE rowid NOT IN (SELECT rowid FROM history ORDER BY lastWatched DESC LIMIT :keep)")
    suspend fun trimHistory(keep: Int)

    // --- Contrôle parental ---------------------------------------------------------------
    @Query("SELECT id FROM locked_categories WHERE type = :type")
    suspend fun lockedCategoryIds(type: Int): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun lockCategory(l: LockedCategoryEntity)

    @Query("DELETE FROM locked_categories WHERE type = :type AND id = :id")
    suspend fun unlockCategory(type: Int, id: String)

    // --- EPG -----------------------------------------------------------------------------
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEpg(list: List<EpgEntity>)

    @Query("SELECT * FROM epg WHERE streamId = :streamId AND endMs > :nowMs ORDER BY startMs LIMIT :limit")
    suspend fun epg(streamId: Long, nowMs: Long, limit: Int): List<EpgEntity>

    @Query("DELETE FROM epg WHERE endMs < :beforeMs")
    suspend fun purgeEpg(beforeMs: Long)

    @Query("DELETE FROM epg")
    suspend fun clearEpg()
}

@Database(
    entities = [
        CategoryEntity::class, StreamEntity::class, FavoriteEntity::class,
        LockedCategoryEntity::class, HistoryEntity::class, EpgEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class AlphaDb : RoomDatabase() {
    abstract fun dao(): CatalogDao
}
