package com.example.sprach_tagebuch.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "entries")
data class Entry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String = "",
    val createdAt: Long,
    val updatedAt: Long = createdAt,
    val mood: Mood? = null,
    @ColumnInfo(defaultValue = "") val tags: List<String> = emptyList(),
    @Embedded(prefix = "place_") val place: Place? = null,
)

/** Wo ein Eintrag entstanden ist. Den Namen kann man ändern, etwa in „Zuhause“. */
data class Place(val name: String, val latitude: Double, val longitude: Double)

/** Schlagwörter stehen zeilenweise in einer Spalte; Zeilenumbrüche kommen in ihnen nicht vor. */
class TagConverter {
    @TypeConverter
    fun toText(tags: List<String>): String = tags.joinToString("\n")

    @TypeConverter
    fun toTags(text: String): List<String> = text.split("\n").filter { it.isNotEmpty() }
}

/** Stimmung eines Eintrags. Die Namen stehen in Datenbank und Sicherung, also nicht umbenennen. */
enum class Mood(val symbol: String) {
    HAPPY("😊"),
    CALM("😌"),
    THOUGHTFUL("🤔"),
    SAD("😢"),
    ANGRY("😠"),
}

/** Die Namen stehen in Datenbank und Sicherung, also nicht umbenennen. */
enum class AttachmentKind { IMAGE, AUDIO, VIDEO }

/** Ein Bild, Video oder Audio-Memo. Die Datei selbst liegt im privaten Ordner der App. */
@Entity(
    tableName = "attachments",
    foreignKeys = [
        ForeignKey(
            entity = Entry::class,
            parentColumns = ["id"],
            childColumns = ["entryId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("entryId")],
)
data class Attachment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val entryId: Long,
    val kind: AttachmentKind,
    val fileName: String,
    val durationMs: Long = 0,
)

data class DiaryEntry(
    @Embedded val entry: Entry,
    @Relation(parentColumn = "id", entityColumn = "entryId")
    val attachments: List<Attachment>,
) {
    val images get() = attachments.filter { it.kind == AttachmentKind.IMAGE }
    val memos get() = attachments.filter { it.kind == AttachmentKind.AUDIO }
    val videos get() = attachments.filter { it.kind == AttachmentKind.VIDEO }

    /** Das Bild für die Liste: ein Foto, sonst der Anfang eines Videos. */
    val cover get() = images.firstOrNull() ?: videos.firstOrNull()
    val isBlank get() = entry.text.isBlank() && entry.mood == null && entry.tags.isEmpty() && entry.place == null &&
        attachments.isEmpty()
}

@Dao
interface DiaryDao {
    @Transaction
    @Query("SELECT * FROM entries ORDER BY createdAt DESC, id DESC")
    fun observeAll(): Flow<List<DiaryEntry>>

    @Transaction
    @Query("SELECT * FROM entries WHERE id = :id")
    suspend fun find(id: Long): DiaryEntry?

    @Transaction
    @Query("SELECT * FROM entries")
    suspend fun all(): List<DiaryEntry>

    @Insert
    suspend fun insert(entry: Entry): Long

    @Query("UPDATE entries SET text = :text, updatedAt = :now WHERE id = :id")
    suspend fun updateText(id: Long, text: String, now: Long)

    @Query("UPDATE entries SET mood = :mood WHERE id = :id")
    suspend fun updateMood(id: Long, mood: Mood?)

    @Query("UPDATE entries SET tags = :tags WHERE id = :id")
    suspend fun updateTags(id: Long, tags: List<String>)

    @Query(
        "UPDATE entries SET place_name = :name, place_latitude = :latitude, place_longitude = :longitude WHERE id = :id",
    )
    suspend fun updatePlace(id: Long, name: String?, latitude: Double?, longitude: Double?)

    @Query("DELETE FROM entries WHERE id = :id")
    suspend fun delete(id: Long)

    @Insert
    suspend fun insert(attachment: Attachment): Long

    @Query("DELETE FROM attachments WHERE id = :id")
    suspend fun deleteAttachment(id: Long)
}

@Database(entities = [Entry::class, Attachment::class], version = 4, exportSchema = true)
@TypeConverters(TagConverter::class)
abstract class DiaryDatabase : RoomDatabase() {
    abstract fun dao(): DiaryDao

    companion object {
        /** Version 2.0 der App: Einträge haben eine Stimmung. Vorhandene Einträge bleiben, wie sie sind. */
        val ADD_MOOD = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) = db.execSQL("ALTER TABLE entries ADD COLUMN mood TEXT")
        }

        /** Version 3.0 der App: Einträge haben Schlagwörter. */
        val ADD_TAGS = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) =
                db.execSQL("ALTER TABLE entries ADD COLUMN tags TEXT NOT NULL DEFAULT ''")
        }

        /** Version 3.5 der App: Einträge haben einen Standort. */
        val ADD_PLACE = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE entries ADD COLUMN place_name TEXT")
                db.execSQL("ALTER TABLE entries ADD COLUMN place_latitude REAL")
                db.execSQL("ALTER TABLE entries ADD COLUMN place_longitude REAL")
            }
        }
    }
}
