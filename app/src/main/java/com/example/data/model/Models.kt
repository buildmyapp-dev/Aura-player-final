package com.example.data.model

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Immutable
@Entity(tableName = "media_items")
data class MediaItem(
    @PrimaryKey val id: String,
    val name: String,
    val type: String, // "audio" or "video"
    val size: Long,
    val duration: Long = 0L, // in seconds
    val uri: String,
    val folder: String = "Download",
    val format: String = "MP4",
    val artist: String? = null,
    val album: String? = null,
    val bitrate: String? = null,
    val addedAt: Long = System.currentTimeMillis(),
    val isFavorite: Boolean = false,
    val lastPlayedPosition: Long = 0L, // in seconds
    val playCount: Int = 0,
    val lastPlayedAt: Long = 0L,
    val introDetectedStartMs: Long = -1L, // -1 = not analyzed yet, 0 = none detected
    val introManualStartMs: Long = -1L, // -1 = use automatic detection
    val introSkipDisabled: Boolean = false
)

@Immutable
@Entity(tableName = "vault_items")
data class VaultItem(
    @PrimaryKey val id: String,
    val itemNumber: Int,
    val title: String,
    val type: String, // "video", "photo", or "text"
    val uri: String? = null,
    val content: String = "",
    val size: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val isPinned: Boolean = false,
    val isLocked: Boolean = false,
    val lockPin: String? = null,
    val notes: String = "",
    val originalFolder: String = "Movies",
    val originalMediaId: String? = null
)

@Immutable
@Entity(tableName = "notes")
data class NoteItem(
    @PrimaryKey val id: String,
    val title: String,
    val content: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isPinned: Boolean = false
)

@Immutable
@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Immutable
@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "mediaId"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["playlistId"]),
        Index(value = ["mediaId"])
    ]
)
data class PlaylistTrackCrossRef(
    val playlistId: String,
    val mediaId: String,
    val addedAt: Long = System.currentTimeMillis()
)

/**
 * Local safe custom display labels / renames for songs, videos, folders, artists, and albums.
 * Stored inside Aura Player's Room DB so OS MediaStore files are never corrupted or faked.
 */
@Immutable
@Entity(tableName = "custom_labels")
data class CustomLabelEntity(
    @PrimaryKey val targetKey: String, // e.g., "media:<id>", "folder:<name>", "artist:<name>", "album:<name>", "video_folder:<name>"
    val customTitle: String,
    val note: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * My Hisab customer / supplier profile.
 * openingBalancePaise uses signed paise (1 Rupee = 100 paise):
 *   > 0 : Receivable (पैसे लेने हैं - customer owes you)
 *   < 0 : Payable (पैसे देने हैं - you owe customer)
 */
@Immutable
@Entity(
    tableName = "hisab_customers",
    indices = [Index(value = ["normalizedPhone"])]
)
data class HisabCustomerEntity(
    @PrimaryKey val id: String,
    val name: String,
    val phone: String,
    val normalizedPhone: String,
    val address: String = "",
    val notes: String = "",
    val customerType: String = TYPE_CUSTOMER, // "CUSTOMER" or "SUPPLIER"
    val category: String = "General",
    val openingBalancePaise: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val referenceCode: String = ""
) {
    companion object {
        const val TYPE_CUSTOMER = "CUSTOMER"
        const val TYPE_SUPPLIER = "SUPPLIER"
    }
}

/**
 * My Hisab ledger transaction entry.
 * amountPaise is always strictly positive (> 0).
 * type is "RECEIVED" (payment received from customer -> lowers receivable / raises payable)
 * or "GIVEN" (credit/payment given to customer -> raises receivable / lowers payable).
 * description is strictly OPTIONAL.
 */
@Immutable
@Entity(
    tableName = "hisab_transactions",
    foreignKeys = [
        ForeignKey(
            entity = HisabCustomerEntity::class,
            parentColumns = ["id"],
            childColumns = ["customerId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["customerId"]),
        Index(value = ["timestamp"])
    ]
)
data class HisabTransactionEntity(
    @PrimaryKey val id: String,
    val customerId: String,
    val amountPaise: Long,
    val type: String, // "RECEIVED" or "GIVEN"
    val description: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val TYPE_RECEIVED = "RECEIVED"
        const val TYPE_GIVEN = "GIVEN"
        const val TYPE_CREDIT = "CREDIT"
        const val TYPE_DEBIT = "DEBIT"
        const val TYPE_PAYMENT = "PAYMENT"
        const val TYPE_ADJUSTMENT_ADD = "ADJUSTMENT_ADD"
        const val TYPE_ADJUSTMENT_SUB = "ADJUSTMENT_SUB"

        val ALL_TYPES = listOf(
            TYPE_RECEIVED,
            TYPE_GIVEN,
            TYPE_CREDIT,
            TYPE_DEBIT,
            TYPE_PAYMENT,
            TYPE_ADJUSTMENT_ADD,
            TYPE_ADJUSTMENT_SUB
        )

        /**
         * Returns true if this transaction increases what the customer owes you (receivable),
         * false if it reduces receivable / represents payment received.
         */
        fun isReceivableIncrease(type: String): Boolean {
            return type == TYPE_GIVEN || type == TYPE_CREDIT || type == TYPE_ADJUSTMENT_ADD
        }

        fun displayLabel(type: String): String = when (type) {
            TYPE_RECEIVED -> "Money Received"
            TYPE_GIVEN -> "Money Given"
            TYPE_CREDIT -> "Credit"
            TYPE_DEBIT -> "Debit"
            TYPE_PAYMENT -> "Payment"
            TYPE_ADJUSTMENT_ADD -> "Balance Adjustment (+)"
            TYPE_ADJUSTMENT_SUB -> "Balance Adjustment (-)"
            else -> type
        }
    }
}

@Immutable
@Entity(
    tableName = "hisab_reminders",
    foreignKeys = [
        ForeignKey(
            entity = HisabCustomerEntity::class,
            parentColumns = ["id"],
            childColumns = ["customerId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["customerId"]),
        Index(value = ["scheduledAt"])
    ]
)
data class HisabReminderEntity(
    @PrimaryKey val id: String,
    val customerId: String,
    val customerName: String,
    val amountPaise: Long,
    val message: String,
    val scheduledAt: Long,
    val isCompleted: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val referenceCode: String = ""
)

@Immutable
data class EqualizerPreset(
    val id: String,
    val name: String,
    val gains: List<Int> // 5 bands: 60Hz, 230Hz, 910Hz, 3.6kHz, 14kHz in dB
)

val DEFAULT_EQUALIZER_PRESETS = listOf(
    EqualizerPreset("flat", "Flat / Normal", listOf(0, 0, 0, 0, 0)),
    EqualizerPreset("bass", "Bass Boost", listOf(7, 5, 1, 0, -1)),
    EqualizerPreset("vocal", "Vocal Clarity", listOf(-2, 1, 6, 4, 1)),
    EqualizerPreset("pop", "Pop Hits", listOf(3, 2, 0, 2, 5)),
    EqualizerPreset("rock", "Rock Power", listOf(6, 4, -1, 3, 6)),
    EqualizerPreset("electronic", "Electronic Dance", listOf(7, 4, 0, 4, 6))
)

enum class AppTheme(
    val displayName: String,
    val subtitle: String,
    val badgeTag: String,
    val isSimplePreset: Boolean = false,
    val isGlassTheme: Boolean = false,
    val isAnimeTheme: Boolean = false
) {
    // Clean, Simple Professional Presets (no heavy glassmorphism)
    AMOLED_BLACK_CYAN("AMOLED Black + Cyan", "Pure OLED black & crisp cyan", "Simple", isSimplePreset = true),
    BLACK_WHITE("Black + White", "Minimalist monochrome dark contrast", "Simple", isSimplePreset = true),
    WHITE_BLACK("White + Black", "Clean daylight white & jet black", "Light", isSimplePreset = true),
    ORANGE_WHITE("Orange + White", "Vibrant orange & crisp white studio", "Light", isSimplePreset = true),
    NAVY_BLUE_WHITE("Navy Blue + White", "Classic navy blue & crisp white", "Light", isSimplePreset = true),
    DARK_GREY_ORANGE("Dark Grey + Orange", "Graphite slate & bold orange accent", "Simple", isSimplePreset = true),
    PURPLE_WHITE("Purple + White", "Clean royal purple & white daylight", "Light", isSimplePreset = true),

    // Premium Glassmorphism Themes (translucent surfaces, glowing frosted borders, high contrast)
    FROSTED_GLASS("Frosted Glass", "Translucent slate mist & crisp pearl rim", "Glass", isGlassTheme = true),
    ARCTIC_GLASS("Arctic Glass", "Icy cyan frosted glass & polar sheen", "Glass", isGlassTheme = true),
    PRISM_GLASS("Prism Glass", "Iridescent glass edge & magenta-cyan glow", "Glass", isGlassTheme = true),
    OBSIDIAN_GLASS("Obsidian Glass", "Smoked dark glass & electric teal halo", "Glass", isGlassTheme = true),

    // Anime-Inspired Atmospheric Themes (original palettes & lighting, zero copyrighted assets)
    ANIME_NEON_CITY("Anime Neon City", "Midnight indigo & neon horizon lights", "Anime", isAnimeTheme = true),
    CYBERPUNK_ANIME("Cyberpunk Anime", "Electric yellow, cyan & violet skyline", "Anime", isAnimeTheme = true),
    SAKURA_PINK("Sakura Pink", "Twilight blossom pink & warm rose glow", "Anime", isAnimeTheme = true),
    DARK_ANIME_NIGHT("Dark Anime Night", "Moonlit cobalt & silver-indigo drift", "Anime", isAnimeTheme = true),
    ELECTRIC_BLUE_ANIME("Electric Blue Anime", "Storm sapphire & lightning cyan surge", "Anime", isAnimeTheme = true),
    PURPLE_FANTASY_ANIME("Purple Fantasy Anime", "Royal amethyst & aurora orchid mist", "Anime", isAnimeTheme = true),

    // Existing Aura Player Signature Themes (default remains CYBERPUNK_NEON)
    CYBERPUNK_NEON("Cyberpunk Neon", "Electric cyan & magenta grid", "Cyber"),
    AURORA_GLOW("Aurora Glow", "Northern teal & emerald ribbons", "Aurora"),
    AMOLED_BLACK("AMOLED Black", "Pure pitch black & ice accent", "AMOLED"),
    OCEAN_BLUE("Ocean Blue", "Abyssal sapphire & aqua tide", "Ocean"),
    PURPLE_GALAXY("Purple Galaxy", "Cosmic violet & stardust mist", "Galaxy"),
    SUNSET_GRADIENT("Sunset Gradient", "Amber horizon & coral dusk", "Sunset"),
    EMERALD_GLASS("Emerald Glass", "Frosted jade & mint refraction", "Glass", isGlassTheme = true),
    CRIMSON_NEON("Crimson Neon", "Ruby laser & obsidian edge", "Crimson"),
    ARCTIC_FROST("Arctic Frost", "Glacier ice & crisp silver", "Frost"),
    MIDNIGHT_LUXURY("Midnight Luxury", "Champagne gold & velvet navy", "Luxury"),
    ELECTRIC_VIOLET("Electric Violet", "High-voltage indigo & ultraviolet", "Violet"),
    MATRIX_GREEN("Matrix Green", "Phosphor green digital rain", "Matrix"),
    ROSE_GOLD("Rose Gold", "Blush metallic & warm plum", "Rose"),
    HOLOGRAPHIC("Holographic", "Iridescent prism shimmer", "Holo"),
    DEEP_SPACE("Deep Space", "Infinite cosmos & pulsar rings", "Space"),
    CUSTOM_PHOTO("Custom Photo", "Your personal gallery background", "Custom");

    companion object {
        val simplePresets: List<AppTheme>
            get() = entries.filter { it.isSimplePreset }

        val glassThemes: List<AppTheme>
            get() = entries.filter { it.isGlassTheme }

        val animeThemes: List<AppTheme>
            get() = entries.filter { it.isAnimeTheme }

        val signatureThemes: List<AppTheme>
            get() = entries.filter { !it.isSimplePreset && !it.isGlassTheme && !it.isAnimeTheme }

        fun fromStoredName(stored: String?): AppTheme {
            if (stored.isNullOrBlank()) return CYBERPUNK_NEON
            entries.firstOrNull { it.name == stored }?.let { return it }
            // Graceful migration for legacy theme names from earlier versions
            return when (stored) {
                "NEON_ANIME" -> ANIME_NEON_CITY
                "CYBER_NINJA" -> CRIMSON_NEON
                "SAKURA_DREAM" -> SAKURA_PINK
                "DARK_SHADOW" -> PURPLE_GALAXY
                "GALAXY_ANIME" -> PURPLE_FANTASY_ANIME
                "ELECTRIC_AURA" -> ELECTRIC_BLUE_ANIME
                "CUSTOM" -> CUSTOM_PHOTO
                else -> CYBERPUNK_NEON
            }
        }
    }
}

enum class PlayerTemplate(val displayName: String, val desc: String) {
    CYBER_NEON("Cyberpunk Neon Wave", "Glowing cyan-violet frequency visualizer & HUD"),
    VINYL_RETRO("Vinyl Turntable Classic", "33 RPM spinning phonograph disc & tonearm"),
    GLASS_AURORA("Glassmorphism Aurora", "Frosted glass card with dynamic pastel light bloom"),
    STUDIO_CASSETTE("Studio Cassette Deck", "Dual rotating spools & analog LED VU meter"),
    PULSAR_RADIAL("Radial Pulsar Visualizer", "360-degree circular audio wave pulse ring"),
    ALBUM_STAGE("Cinematic Album Stage", "High-res full-bleed album showcase with peeking disc")
}
