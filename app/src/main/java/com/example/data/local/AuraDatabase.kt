package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.CustomLabelEntity
import com.example.data.model.HisabCustomerEntity
import com.example.data.model.HisabReminderEntity
import com.example.data.model.HisabTransactionEntity
import com.example.data.model.MediaItem
import com.example.data.model.NoteItem
import com.example.data.model.PlaylistEntity
import com.example.data.model.PlaylistTrackCrossRef
import com.example.data.model.VaultItem
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaDao {
    @Query("SELECT * FROM media_items ORDER BY addedAt DESC")
    fun getAllMedia(): Flow<List<MediaItem>>

    @Query("SELECT * FROM media_items ORDER BY addedAt DESC")
    suspend fun getAllMediaSnapshot(): List<MediaItem>

    @Query("SELECT * FROM media_items WHERE type = :type ORDER BY addedAt DESC")
    fun getMediaByType(type: String): Flow<List<MediaItem>>

    @Query("SELECT * FROM media_items WHERE type = 'audio' AND isFavorite = 1 ORDER BY addedAt DESC")
    fun getFavoriteAudio(): Flow<List<MediaItem>>

    @Query("UPDATE media_items SET isFavorite = :isFavorite WHERE id = :id")
    suspend fun updateFavorite(id: String, isFavorite: Boolean)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: MediaItem)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<MediaItem>)

    @Update
    suspend fun update(item: MediaItem)

    @Query("DELETE FROM media_items WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM media_items WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("SELECT COUNT(*) FROM media_items WHERE id LIKE 'sample-%' OR uri LIKE 'asset://%' OR id LIKE 'recorded-%'")
    suspend fun countSampleAndLegacyCameraMedia(): Int

    @Query("DELETE FROM media_items WHERE id LIKE 'sample-%' OR uri LIKE 'asset://%' OR id LIKE 'recorded-%'")
    suspend fun deleteSampleAndLegacyCameraMedia()

    @Query("UPDATE media_items SET lastPlayedAt = :playedAtMs WHERE id = :id")
    suspend fun updateLastPlayedAt(id: String, playedAtMs: Long)

    @Query("UPDATE media_items SET playCount = playCount + 1, lastPlayedAt = :playedAtMs WHERE id = :id")
    suspend fun incrementPlayCount(id: String, playedAtMs: Long)

    @Query("UPDATE media_items SET introDetectedStartMs = :detectedMs WHERE id = :id")
    suspend fun updateDetectedIntroStart(id: String, detectedMs: Long)

    @Query("UPDATE media_items SET introManualStartMs = :manualMs, introSkipDisabled = :disabled WHERE id = :id")
    suspend fun updateManualIntroSetting(id: String, manualMs: Long, disabled: Boolean)

    @Query("UPDATE media_items SET introDetectedStartMs = -1, introManualStartMs = -1, introSkipDisabled = 0 WHERE id = :id")
    suspend fun resetIntroDetection(id: String)
}

@Dao
interface VaultDao {
    @Query("SELECT * FROM vault_items ORDER BY isPinned DESC, createdAt DESC")
    fun getAllVaultItems(): Flow<List<VaultItem>>

    @Query("SELECT * FROM vault_items ORDER BY isPinned DESC, createdAt DESC")
    suspend fun getAllVaultItemsSnapshot(): List<VaultItem>

    @Query("SELECT * FROM vault_items WHERE type = :type ORDER BY isPinned DESC, createdAt DESC")
    fun getVaultItemsByType(type: String): Flow<List<VaultItem>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: VaultItem)

    @Update
    suspend fun update(item: VaultItem)

    @Query("DELETE FROM vault_items WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes ORDER BY isPinned DESC, updatedAt DESC")
    fun getAllNotes(): Flow<List<NoteItem>>

    @Query("SELECT * FROM notes ORDER BY isPinned DESC, updatedAt DESC")
    suspend fun getAllNotesSnapshot(): List<NoteItem>

    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1")
    suspend fun getNoteById(id: String): NoteItem?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(note: NoteItem)

    @Update
    suspend fun update(note: NoteItem)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM notes")
    suspend fun deleteAll()
}

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY updatedAt DESC")
    fun getAllPlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlist_tracks ORDER BY addedAt DESC")
    fun getAllPlaylistTracks(): Flow<List<PlaylistTrackCrossRef>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylist(playlist: PlaylistEntity)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addTrackToPlaylist(ref: PlaylistTrackCrossRef)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND mediaId = :mediaId")
    suspend fun removeTrackFromPlaylist(playlistId: String, mediaId: String)

    @Query("DELETE FROM playlist_tracks")
    suspend fun deleteAllPlaylistTracks()

    @Query("DELETE FROM playlists")
    suspend fun deleteAllPlaylists()
}

@Dao
interface CustomLabelDao {
    @Query("SELECT * FROM custom_labels")
    fun getAllCustomLabels(): Flow<List<CustomLabelEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLabel(label: CustomLabelEntity)

    @Query("DELETE FROM custom_labels WHERE targetKey = :targetKey")
    suspend fun deleteLabel(targetKey: String)

    @Query("DELETE FROM custom_labels")
    suspend fun deleteAllLabels()
}

@Dao
interface HisabDao {
    @Query("SELECT * FROM hisab_customers ORDER BY updatedAt DESC")
    fun getAllCustomers(): Flow<List<HisabCustomerEntity>>

    @Query("SELECT * FROM hisab_customers ORDER BY updatedAt DESC")
    suspend fun getAllCustomersSnapshot(): List<HisabCustomerEntity>

    @Query("SELECT * FROM hisab_customers WHERE id = :id LIMIT 1")
    suspend fun getCustomerById(id: String): HisabCustomerEntity?

    @Query("SELECT * FROM hisab_customers WHERE normalizedPhone = :normalizedPhone LIMIT 1")
    suspend fun findCustomerByNormalizedPhone(normalizedPhone: String): HisabCustomerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomer(customer: HisabCustomerEntity)

    @Query("DELETE FROM hisab_customers WHERE id = :id")
    suspend fun deleteCustomerById(id: String)

    @Query("SELECT * FROM hisab_transactions ORDER BY timestamp DESC, createdAt DESC")
    fun getAllTransactions(): Flow<List<HisabTransactionEntity>>

    @Query("SELECT * FROM hisab_transactions ORDER BY timestamp DESC, createdAt DESC")
    suspend fun getAllTransactionsSnapshot(): List<HisabTransactionEntity>

    @Query("SELECT * FROM hisab_transactions WHERE customerId = :customerId ORDER BY timestamp DESC, createdAt DESC")
    fun getTransactionsForCustomer(customerId: String): Flow<List<HisabTransactionEntity>>

    @Query("SELECT * FROM hisab_transactions WHERE customerId = :customerId ORDER BY timestamp ASC, createdAt ASC")
    suspend fun getTransactionsForCustomerChronological(customerId: String): List<HisabTransactionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTransaction(transaction: HisabTransactionEntity)

    @Query("DELETE FROM hisab_transactions WHERE id = :id")
    suspend fun deleteTransactionById(id: String)

    @Query("UPDATE hisab_customers SET updatedAt = :updatedAt WHERE id = :customerId")
    suspend fun touchCustomerUpdatedAt(customerId: String, updatedAt: Long)

    @Query("SELECT * FROM hisab_reminders ORDER BY isCompleted ASC, scheduledAt ASC")
    fun getAllReminders(): Flow<List<HisabReminderEntity>>

    @Query("SELECT * FROM hisab_reminders ORDER BY scheduledAt ASC")
    suspend fun getAllRemindersSnapshot(): List<HisabReminderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReminder(reminder: HisabReminderEntity)

    @Query("UPDATE hisab_reminders SET isCompleted = :completed WHERE id = :id")
    suspend fun setReminderCompleted(id: String, completed: Boolean)

    @Query("DELETE FROM hisab_reminders WHERE id = :id")
    suspend fun deleteReminderById(id: String)

    @Query("DELETE FROM hisab_reminders")
    suspend fun deleteAllReminders()

    @Query("DELETE FROM hisab_transactions")
    suspend fun deleteAllTransactions()

    @Query("DELETE FROM hisab_customers")
    suspend fun deleteAllCustomers()
}

@Database(
    entities = [
        MediaItem::class,
        VaultItem::class,
        NoteItem::class,
        PlaylistEntity::class,
        PlaylistTrackCrossRef::class,
        CustomLabelEntity::class,
        HisabCustomerEntity::class,
        HisabTransactionEntity::class,
        HisabReminderEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class AuraDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao
    abstract fun vaultDao(): VaultDao
    abstract fun noteDao(): NoteDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun customLabelDao(): CustomLabelDao
    abstract fun hisabDao(): HisabDao

    companion object {
        @Volatile
        private var INSTANCE: AuraDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `notes` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `isPinned` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `playlists` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `playlist_tracks` (
                        `playlistId` TEXT NOT NULL,
                        `mediaId` TEXT NOT NULL,
                        `addedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`playlistId`, `mediaId`),
                        FOREIGN KEY(`playlistId`) REFERENCES `playlists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_tracks_playlistId` ON `playlist_tracks` (`playlistId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_tracks_mediaId` ON `playlist_tracks` (`mediaId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `custom_labels` (
                        `targetKey` TEXT NOT NULL,
                        `customTitle` TEXT NOT NULL,
                        `note` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`targetKey`)
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `hisab_customers` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `phone` TEXT NOT NULL,
                        `normalizedPhone` TEXT NOT NULL,
                        `address` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `customerType` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `openingBalancePaise` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_hisab_customers_normalizedPhone` ON `hisab_customers` (`normalizedPhone`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `hisab_transactions` (
                        `id` TEXT NOT NULL,
                        `customerId` TEXT NOT NULL,
                        `amountPaise` INTEGER NOT NULL,
                        `type` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`customerId`) REFERENCES `hisab_customers`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_hisab_transactions_customerId` ON `hisab_transactions` (`customerId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_hisab_transactions_timestamp` ON `hisab_transactions` (`timestamp`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `hisab_reminders` (
                        `id` TEXT NOT NULL,
                        `customerId` TEXT NOT NULL,
                        `customerName` TEXT NOT NULL,
                        `amountPaise` INTEGER NOT NULL,
                        `message` TEXT NOT NULL,
                        `scheduledAt` INTEGER NOT NULL,
                        `isCompleted` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`customerId`) REFERENCES `hisab_customers`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_hisab_reminders_customerId` ON `hisab_reminders` (`customerId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_hisab_reminders_scheduledAt` ON `hisab_reminders` (`scheduledAt`)")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `media_items` ADD COLUMN `playCount` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `media_items` ADD COLUMN `lastPlayedAt` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `media_items` ADD COLUMN `introDetectedStartMs` INTEGER NOT NULL DEFAULT -1")
                db.execSQL("ALTER TABLE `media_items` ADD COLUMN `introManualStartMs` INTEGER NOT NULL DEFAULT -1")
                db.execSQL("ALTER TABLE `media_items` ADD COLUMN `introSkipDisabled` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `hisab_customers` ADD COLUMN `referenceCode` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `hisab_reminders` ADD COLUMN `referenceCode` TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getDatabase(context: Context): AuraDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AuraDatabase::class.java,
                    "aura_player.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
