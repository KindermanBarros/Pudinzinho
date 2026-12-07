package com.kinderman.pudinzinho.data.spotify

import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.RoomDatabase
import androidx.room3.Transaction

@Entity(tableName = "cached_tracks", indices = [Index("usedAtMs")])
data class CachedMusicTrack(
    @PrimaryKey val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val imageUrl: String?,
    val artistsJson: String,
    val usedAtMs: Long,
)

@Entity(tableName = "cached_covers", indices = [Index("usedAtMs")])
data class CachedAlbumCover(
    @PrimaryKey val albumKey: String,
    val fileName: String,
    val sizeBytes: Long,
    val usedAtMs: Long,
)

@Dao
abstract class MusicCacheDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun putTrack(track: CachedMusicTrack)

    @Query("SELECT * FROM cached_tracks WHERE uri = :uri")
    abstract suspend fun track(uri: String): CachedMusicTrack?

    @Query("UPDATE cached_tracks SET usedAtMs = :now WHERE uri = :uri")
    abstract suspend fun touchTrack(uri: String, now: Long)

    @Query("SELECT COUNT(*) FROM cached_tracks")
    abstract suspend fun trackCount(): Int

    @Query("DELETE FROM cached_tracks WHERE uri NOT IN " +
        "(SELECT uri FROM cached_tracks ORDER BY usedAtMs DESC, uri LIMIT 1000)")
    abstract suspend fun trimTracks()

    @Transaction
    open suspend fun remember(track: CachedMusicTrack) {
        putTrack(track)
        trimTracks()
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun putCover(cover: CachedAlbumCover)

    @Query("SELECT * FROM cached_covers WHERE albumKey = :key")
    abstract suspend fun cover(key: String): CachedAlbumCover?

    @Query("SELECT * FROM cached_covers ORDER BY usedAtMs DESC, albumKey")
    abstract suspend fun covers(): List<CachedAlbumCover>

    @Query("UPDATE cached_covers SET usedAtMs = :now WHERE albumKey = :key")
    abstract suspend fun touchCover(key: String, now: Long)

    @Query("DELETE FROM cached_covers WHERE albumKey = :key")
    abstract suspend fun removeCover(key: String)

    @Transaction
    open suspend fun storeCover(
        cover: CachedAlbumCover,
        maxCovers: Int,
        maxBytes: Long,
    ): List<CachedAlbumCover> {
        putCover(cover)
        var bytes = 0L
        return covers().filterIndexed { index, entry ->
            bytes += entry.sizeBytes
            (index >= maxCovers || bytes > maxBytes).also { if (it) removeCover(entry.albumKey) }
        }
    }
}

/** Public song metadata and disposable artwork index; independent of account listening history. */
@Database(entities = [CachedMusicTrack::class, CachedAlbumCover::class], version = 1,
    exportSchema = true)
abstract class MusicCacheDatabase : RoomDatabase() {
    abstract fun entries(): MusicCacheDao
}
