package com.bismopower.app.data.db

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** Una canción encontrada en MediaStore. El id es el mismo de MediaStore. */
@Entity(
    tableName = "tracks",
    indices = [Index("albumId"), Index("artist"), Index("folder")],
)
data class TrackEntity(
    @PrimaryKey val id: Long,
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val trackNumber: Int,
    val year: Int,
    val folder: String,
    val dateAdded: Long,
    /** MP3, FLAC, WAV, M4A… ("" si no se sabe). Ver [com.bismopower.app.library.AudioFormat]. */
    @ColumnInfo(defaultValue = "''") val format: String = "",
    /** kbps (de MediaStore, Android 11+; antes se calcula con el tamaño y la duración). */
    @ColumnInfo(defaultValue = "0") val bitrate: Int = 0,
    /** Hz y bits por muestra: de MediaStore (Android 14+) o del encabezado del FLAC/WAV. 0 = no se sabe. */
    @ColumnInfo(defaultValue = "0") val sampleRate: Int = 0,
    @ColumnInfo(defaultValue = "0") val bits: Int = 0,
)

/** Lo ya leído del encabezado de un archivo, para no volver a abrirlo en cada escaneo. */
data class AudioHeaderRow(
    val id: Long,
    val sampleRate: Int,
    val bits: Int,
)

data class AlbumRow(
    val albumId: Long,
    /** Una canción del álbum, para mostrar su carátula. */
    val firstTrackId: Long,
    val album: String,
    val artist: String,
    val count: Int,
    val year: Int,
)

data class ArtistRow(
    val artist: String,
    val firstTrackId: Long,
    val albums: Int,
    val count: Int,
    val albumId: Long,
)

data class FolderRow(
    val folder: String,
    val firstTrackId: Long,
    val count: Int,
    val albumId: Long,
)

@Dao
interface TrackDao {
    @Query("SELECT * FROM tracks ORDER BY title COLLATE NOCASE")
    fun all(): Flow<List<TrackEntity>>

    @Query("SELECT id, sampleRate, bits FROM tracks WHERE bits > 0 OR sampleRate > 0")
    suspend fun audioHeaders(): List<AudioHeaderRow>

    @Query(
        "SELECT albumId, MIN(id) AS firstTrackId, album, MAX(artist) AS artist, COUNT(*) AS count, MAX(year) AS year " +
            "FROM tracks GROUP BY albumId ORDER BY album COLLATE NOCASE",
    )
    fun albums(): Flow<List<AlbumRow>>

    @Query(
        "SELECT artist, MIN(id) AS firstTrackId, COUNT(DISTINCT albumId) AS albums, COUNT(*) AS count, MIN(albumId) AS albumId " +
            "FROM tracks GROUP BY artist ORDER BY artist COLLATE NOCASE",
    )
    fun artists(): Flow<List<ArtistRow>>

    @Query(
        "SELECT folder, MIN(id) AS firstTrackId, COUNT(*) AS count, MIN(albumId) AS albumId " +
            "FROM tracks GROUP BY folder ORDER BY folder COLLATE NOCASE",
    )
    fun folders(): Flow<List<FolderRow>>

    @Query("SELECT * FROM tracks WHERE albumId = :albumId ORDER BY trackNumber, title COLLATE NOCASE")
    fun byAlbum(albumId: Long): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE artist = :artist ORDER BY album COLLATE NOCASE, trackNumber, title COLLATE NOCASE")
    fun byArtist(artist: String): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE folder = :folder ORDER BY title COLLATE NOCASE")
    fun byFolder(folder: String): Flow<List<TrackEntity>>

    @Query("SELECT COUNT(*) FROM tracks")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(tracks: List<TrackEntity>)

    @Query("DELETE FROM tracks")
    suspend fun clear()

    /** Deja la tabla igual a lo que hay en el teléfono ahora mismo. */
    @Transaction
    suspend fun replaceAll(tracks: List<TrackEntity>) {
        if (tracks.isEmpty()) {
            clear()
            return
        }
        // SQLite limita la cantidad de parámetros, por eso se borra en dos pasos.
        val ids = tracks.map { it.id }.toSet()
        val existing = allIds()
        val gone = existing.filter { it !in ids }
        gone.chunked(500).forEach { deleteIds(it) }
        tracks.chunked(500).forEach { upsert(it) }
    }

    @Query("SELECT id FROM tracks")
    suspend fun allIds(): List<Long>

    @Query("SELECT * FROM tracks WHERE id = :id")
    suspend fun byId(id: Long): TrackEntity?

    @Query("SELECT * FROM tracks WHERE id IN (:ids)")
    suspend fun byIds(ids: List<Long>): List<TrackEntity>

    /** Cambia el álbum de estas canciones en la biblioteca guardada (al instante, sin escanear). */
    @Query("UPDATE tracks SET album = :album, albumId = :albumId WHERE id IN (:ids)")
    suspend fun setAlbum(
        ids: List<Long>,
        album: String,
        albumId: Long,
    )

    @Query("DELETE FROM tracks WHERE id IN (:ids)")
    suspend fun deleteIds(ids: List<Long>)
}

@Database(
    entities = [
        TrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
        FavoriteEntity::class,
        PlayStatEntity::class,
        AlbumOverrideEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
abstract class BismoDatabase : RoomDatabase() {
    abstract fun tracks(): TrackDao

    abstract fun playlists(): PlaylistDao

    companion object {
        /** 2 → 3: tabla para los álbumes cambiados a mano (no toca las listas ni las favoritas). */
        private val MIGRATION_2_3 =
            object : Migration(2, 3) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `album_overrides` (`trackId` INTEGER NOT NULL, " +
                            "`album` TEXT NOT NULL, `albumId` INTEGER NOT NULL, PRIMARY KEY(`trackId`))",
                    )
                }
            }

        /** 3 → 4: formato y calidad de cada canción (columnas nuevas en la biblioteca escaneada). */
        private val MIGRATION_3_4 =
            object : Migration(3, 4) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `tracks` ADD COLUMN `format` TEXT NOT NULL DEFAULT ''")
                    db.execSQL("ALTER TABLE `tracks` ADD COLUMN `bitrate` INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("ALTER TABLE `tracks` ADD COLUMN `sampleRate` INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("ALTER TABLE `tracks` ADD COLUMN `bits` INTEGER NOT NULL DEFAULT 0")
                }
            }

        fun build(context: Context): BismoDatabase =
            Room
                .databaseBuilder(context, BismoDatabase::class.java, "bismo.db")
                // La versión 1 solo guardaba la biblioteca escaneada (se vuelve a armar sola).
                // Desde la 2 hay listas y favoritas del usuario: cualquier cambio futuro en las
                // tablas necesita una Migration de verdad para no borrarlas.
                .addMigrations(MIGRATION_2_3, MIGRATION_3_4)
                .fallbackToDestructiveMigrationFrom(dropAllTables = true, 1)
                .build()
    }
}
