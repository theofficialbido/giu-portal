package app.giuportal.core.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import timber.log.Timber
import java.io.File

/**
 * One row per synced page (a portal section, the CMS course list, one course's content), holding the parsed result as
 * JSON. Parsers will change as GIU's pages change; keeping parsed results as JSON avoids a schema migration for every
 * column the portal adds.
 */
@Entity(tableName = "page_cache")
data class PageCacheEntity(
    @PrimaryKey val key: String,
    val json: String,
    val fetchedAt: Long,
    /** SHA-256 of [json]; the sync engine diffs on it to decide whether anything changed. */
    val contentHash: String,
    val parserVersion: Int,
)

/** When a page was last fetched, without its JSON. */
data class CacheFetchedAt(
    val key: String,
    val fetchedAt: Long,
)

@Dao
interface CacheDao {
    @Query("SELECT * FROM page_cache WHERE `key` = :key")
    fun observe(key: String): Flow<PageCacheEntity?>

    @Query("SELECT `key`, fetchedAt FROM page_cache WHERE `key` IN (:keys) AND parserVersion = :parserVersion")
    fun observeFetchedAt(
        keys: List<String>,
        parserVersion: Int,
    ): Flow<List<CacheFetchedAt>>

    @Query("SELECT * FROM page_cache WHERE `key` = :key")
    suspend fun get(key: String): PageCacheEntity?

    @Upsert
    suspend fun put(entity: PageCacheEntity)

    @Query("DELETE FROM page_cache")
    suspend fun clear()
}

/** Local schedule overrides, edited from the Schedule tab (tap a cell, then Edit). */
@Entity(tableName = "schedule_edit", primaryKeys = ["day", "slot"])
data class ScheduleEditEntity(
    val day: String,
    val slot: Int,
    val label: String?,
    val location: String?,
    val hidden: Boolean,
    /** A [app.giuportal.model.SlotType] name, or null to keep the portal's. */
    val type: String? = null,
    val note: String? = null,
    /** ISO date; the cell happens every other week counted from this date's week. */
    val biweeklyFrom: String? = null,
)

@Dao
interface ScheduleEditDao {
    @Query("SELECT * FROM schedule_edit")
    fun observe(): Flow<List<ScheduleEditEntity>>

    @Upsert
    suspend fun put(edit: ScheduleEditEntity)

    @Query("DELETE FROM schedule_edit WHERE day = :day AND slot = :slot")
    suspend fun delete(
        day: String,
        slot: Int,
    )
}

/** CMS items opened in this app (CMS's own "seen" eye only updates when viewed on the website). */
@Entity(tableName = "cms_opened")
data class CmsOpenedEntity(
    @PrimaryKey val itemId: String,
    val openedAt: Long,
)

@Dao
interface CmsOpenedDao {
    @Query("SELECT itemId FROM cms_opened")
    fun observe(): Flow<List<String>>

    @Upsert
    suspend fun put(entity: CmsOpenedEntity)

    @Query("DELETE FROM cms_opened WHERE itemId = :itemId")
    suspend fun remove(itemId: String)
}

/** A downloaded CMS file. [fileName] is generated; [displayName] is only ever shown, never used as a path. */
@Entity(tableName = "download")
data class DownloadEntity(
    @PrimaryKey val itemId: String,
    val fileName: String,
    val displayName: String,
    val mimeType: String,
    val size: Long,
    val downloadedAt: Long,
)

@Dao
interface DownloadDao {
    @Query("SELECT * FROM download")
    fun observe(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM download WHERE itemId = :itemId")
    suspend fun get(itemId: String): DownloadEntity?

    @Upsert
    suspend fun put(entity: DownloadEntity)

    @Query("DELETE FROM download WHERE itemId = :itemId")
    suspend fun delete(itemId: String)
}

@Database(
    entities = [PageCacheEntity::class, ScheduleEditEntity::class, CmsOpenedEntity::class, DownloadEntity::class],
    version = 2,
    exportSchema = true,
)
abstract class GiuDatabase : RoomDatabase() {
    abstract fun cache(): CacheDao

    abstract fun scheduleEdits(): ScheduleEditDao

    abstract fun cmsOpened(): CmsOpenedDao

    abstract fun downloads(): DownloadDao

    companion object {
        const val FILE_NAME = "giu.db"

        /** Version 2 adds type, note and every-other-week to schedule edits. */
        val MIGRATION_1_2 =
            object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE schedule_edit ADD COLUMN type TEXT")
                    db.execSQL("ALTER TABLE schedule_edit ADD COLUMN note TEXT")
                    db.execSQL("ALTER TABLE schedule_edit ADD COLUMN biweeklyFrom TEXT")
                }
            }

        fun file(context: Context) = File(context.noBackupFilesDir, FILE_NAME)

        /**
         * Opens the SQLCipher database with [passphrase] (32 random bytes from the vault). SupportOpenHelperFactory
         * zeroes its copy of the passphrase once the database is open.
         *
         * Room opens lazily, which would leave SQLCipher's key derivation to the first query, after Home is on screen
         * and with every screen waiting on it. Do it here, off the main thread like all callers. A failure just leaves
         * the open to that first query, which reports it as before.
         */
        fun open(
            context: Context,
            passphrase: ByteArray,
        ): GiuDatabase {
            System.loadLibrary("sqlcipher")
            val db =
                Room
                    .databaseBuilder(context, GiuDatabase::class.java, file(context).absolutePath)
                    .openHelperFactory(SupportOpenHelperFactory(passphrase))
                    .addMigrations(MIGRATION_1_2)
                    .build()
            runCatching { db.openHelper.writableDatabase }.onFailure { Timber.w(it, "Database open deferred") }
            return db
        }
    }
}
