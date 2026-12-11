package com.alpha.player.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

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
    indices = [Index("type", "categoryId", "position"), Index("type", "position"), Index("type", "addedAt")],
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
    /** Date d'ajout au catalogue du fournisseur (secondes Unix) ; 0 si inconnue. */
    @ColumnInfo(defaultValue = "0") val addedAt: Long = 0,
    /** Année de sortie (fournie, ou lue dans le titre) ; 0 si inconnue. */
    @ColumnInfo(defaultValue = "0") val year: Int = 0,
    /** Genres et acteurs tels que fournis par le serveur ; null si le catalogue ne les contient pas. */
    val genre: String? = null,
    val actors: String? = null,
    /** Contenu en français d'après le titre ou la catégorie (voir CatalogTags). */
    @ColumnInfo(defaultValue = "0") val french: Boolean = false,
    /** Jours d'archives (rattrapage) annoncés par le fournisseur pour cette chaîne ; 0 si aucun. */
    @ColumnInfo(defaultValue = "0") val archiveDays: Int = 0,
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
    /** Série d'un épisode (pour proposer l'épisode suivant) ; 0 sinon. */
    @ColumnInfo(defaultValue = "0") val parentId: Long = 0,
)

@Entity(tableName = "epg", primaryKeys = ["streamId", "startMs"], indices = [Index("endMs")])
data class EpgEntity(
    val streamId: Long,
    val startMs: Long,
    val endMs: Long,
    val title: String,
    val description: String?,
)

/** Catégorie masquée par l'utilisateur (n'apparaît plus dans les listes). */
@Entity(tableName = "hidden_categories", primaryKeys = ["type", "id"])
data class HiddenCategoryEntity(val type: Int, val id: String)

/** Préférences propres à un flux : format d'image mémorisé par chaîne ou par film. */
@Entity(tableName = "stream_prefs", primaryKeys = ["type", "id"])
data class StreamPrefEntity(val type: Int, val id: Long, val resizeMode: Int)

/** Santé d'une chaîne, relevée uniquement à partir des lectures réelles de l'utilisateur. */
@Entity(tableName = "channel_health")
data class ChannelHealthEntity(
    @androidx.room.PrimaryKey val id: Long,
    val plays: Int,
    val failures: Int,
    val lastOk: Boolean,
    val lastStartupMs: Long,
    val updatedAt: Long,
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

    /** Page de catalogue avec filtres (requête construite par CatalogQuery). */
    @androidx.room.RawQuery
    suspend fun pageFiltered(query: androidx.sqlite.db.SupportSQLiteQuery): List<StreamEntity>

    @Query("SELECT DISTINCT year FROM streams WHERE type = :type AND year > 0 ORDER BY year DESC")
    suspend fun years(type: Int): List<Int>

    @Query("SELECT DISTINCT genre FROM streams WHERE type = :type AND genre IS NOT NULL AND genre != '' LIMIT 3000")
    suspend fun genreFields(type: Int): List<String>

    @Query("SELECT COUNT(*) FROM streams WHERE type = :type AND actors IS NOT NULL AND actors != ''")
    suspend fun countWithActors(type: Int): Int

    @Query("SELECT COUNT(*) FROM streams WHERE type = 0 AND archiveDays > 0")
    suspend fun countWithArchive(): Int

    @Query("SELECT COUNT(*) FROM streams WHERE type = :type AND french = 1")
    suspend fun countFrench(type: Int): Int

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

    /** Derniers ajouts du fournisseur (films ou séries). */
    @Query(
        "SELECT * FROM streams WHERE type = :type AND addedAt > 0 AND (:showAdult OR adult = 0) " +
            "ORDER BY addedAt DESC LIMIT :limit",
    )
    suspend fun recentlyAdded(type: Int, showAdult: Boolean, limit: Int): List<StreamEntity>

    /** Chaîne par numéro (numéro = position dans le catalogue + 1). */
    @Query("SELECT * FROM streams WHERE type = 0 AND position = :position AND (:showAdult OR adult = 0) LIMIT 1")
    suspend fun liveAtPosition(position: Int, showAdult: Boolean): StreamEntity?

    @Query("SELECT DISTINCT categoryId FROM streams WHERE type = :type")
    suspend fun usedCategoryIds(type: Int): List<String>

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

    /** Films et épisodes commencés et non terminés, pour la rangée « Reprendre ». */
    @Query(
        "SELECT * FROM history WHERE type IN (1, 3) AND positionMs > 60000 " +
            "AND (durationMs <= 0 OR positionMs < durationMs - 60000) ORDER BY lastWatched DESC LIMIT :limit",
    )
    suspend fun inProgress(limit: Int): List<HistoryEntity>

    @Query("SELECT * FROM history WHERE type = 3 AND parentId = :seriesId ORDER BY lastWatched DESC LIMIT 1")
    suspend fun lastEpisodeOf(seriesId: Long): HistoryEntity?

    @Query("SELECT * FROM history WHERE type = 3 AND parentId = :seriesId")
    suspend fun episodesWatched(seriesId: Long): List<HistoryEntity>

    // --- Catégories masquées -------------------------------------------------------------
    @Query("SELECT id FROM hidden_categories WHERE type = :type")
    suspend fun hiddenCategoryIds(type: Int): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun hideCategory(h: HiddenCategoryEntity)

    @Query("DELETE FROM hidden_categories")
    suspend fun clearHiddenCategories()

    @Query("SELECT COUNT(*) FROM hidden_categories")
    suspend fun hiddenCategoryCount(): Int

    // --- Préférences par flux / santé des chaînes ----------------------------------------
    @Query("SELECT resizeMode FROM stream_prefs WHERE type = :type AND id = :id")
    suspend fun resizeMode(type: Int, id: Long): Int?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun savePref(p: StreamPrefEntity)

    @Query("SELECT * FROM channel_health WHERE id = :id")
    suspend fun health(id: Long): ChannelHealthEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveHealth(h: ChannelHealthEntity)

    /** Chaînes dont la dernière lecture a échoué. */
    @Query("SELECT id FROM channel_health WHERE lastOk = 0")
    suspend fun failingChannelIds(): List<Long>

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
        HiddenCategoryEntity::class, StreamPrefEntity::class, ChannelHealthEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
abstract class AlphaDb : RoomDatabase() {
    abstract fun dao(): CatalogDao

    companion object {
        /**
         * 1 -> 2 (version 1.1.0) : aucune donnée perdue. Favoris, historique, positions de reprise
         * et catégories verrouillées sont conservés ; seules des colonnes et des tables s'ajoutent.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE streams ADD COLUMN addedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_streams_type_addedAt` ON `streams` (`type`, `addedAt`)")
                db.execSQL("ALTER TABLE history ADD COLUMN parentId INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `hidden_categories` (`type` INTEGER NOT NULL, `id` TEXT NOT NULL, PRIMARY KEY(`type`, `id`))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `stream_prefs` (`type` INTEGER NOT NULL, `id` INTEGER NOT NULL, " +
                        "`resizeMode` INTEGER NOT NULL, PRIMARY KEY(`type`, `id`))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `channel_health` (`id` INTEGER NOT NULL, `plays` INTEGER NOT NULL, " +
                        "`failures` INTEGER NOT NULL, `lastOk` INTEGER NOT NULL, `lastStartupMs` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                )
            }
        }

        /** 2 -> 3 (version 1.4.0) : colonnes des filtres Films/Séries, remplies à la prochaine actualisation du catalogue. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE streams ADD COLUMN year INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE streams ADD COLUMN genre TEXT")
                db.execSQL("ALTER TABLE streams ADD COLUMN actors TEXT")
                db.execSQL("ALTER TABLE streams ADD COLUMN french INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** 3 -> 4 (version 1.5.0) : jours d'archives annoncés par chaîne. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE streams ADD COLUMN archiveDays INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}
