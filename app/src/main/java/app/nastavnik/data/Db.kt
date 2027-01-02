package app.nastavnik.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "conversations")
data class Conversation(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val subject: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = Conversation::class,
            parentColumns = ["id"],
            childColumns = ["conversation_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("conversation_id")],
)
data class Message(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "conversation_id") val conversationId: Long,
    /** "user" или "assistant". */
    val role: String,
    val text: String,
    @ColumnInfo(name = "had_image") val hadImage: Boolean = false,
    /** Сообщение об ошибке — показываем, но не отправляем в историю для модели. */
    @ColumnInfo(name = "is_error") val isError: Boolean = false,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Entity(tableName = "clean_notes")
data class CleanNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "conversation_id") val conversationId: Long?,
    val subject: String,
    val title: String,
    /** JSON чистовика — можно перерисовать без запроса к API. */
    val json: String,
    /** Локальная копия PDF во внутренней папке приложения (её отдаём через FileProvider). */
    @ColumnInfo(name = "pdf_path") val pdfPath: String?,
    /** Пути PNG-страниц через перевод строки. */
    @ColumnInfo(name = "png_paths") val pngPaths: String?,
    /** Куда файл сохранён в общих «Документах» (для показа пользователю). */
    @ColumnInfo(name = "public_path") val publicPath: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    /** Общий для всех устройств идентификатор (синхронизация). */
    @ColumnInfo(defaultValue = "") val uid: String = newUid(),
)

/** Карточка интервального повторения (из чистовика или встроенного примера). */
@Entity(tableName = "cards")
data class CardEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Из какого чистовика; null — пример или чистовик уже удалён. */
    @ColumnInfo(name = "note_id") val noteId: Long?,
    val subject: String,
    val topic: String,
    val front: String,
    val back: String,
    /** Коробка Лейтнера: 0 — новая или забытая, 5 — давно выученная. */
    val box: Int = 0,
    @ColumnInfo(name = "due_at") val dueAt: Long,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    val reviews: Int = 0,
    val lapses: Int = 0,
    @ColumnInfo(defaultValue = "") val uid: String = newUid(),
)

/** Учебное событие для «Прогресса»: ответ наставника, тихая проверка, чистовик, повторённая карточка. */
@Entity(tableName = "activity")
data class ActivityEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val topic: String,
    /** Сколько ошибок нашлось (для карточки — 1, если её забыли). */
    val errors: Int,
    val at: Long,
    @ColumnInfo(defaultValue = "") val uid: String = newUid(),
)

/** Напоминание: «сдать лабу», «купить тетрадь». Повтор — каждый день, по будням или раз в неделю. */
@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey val uid: String = newUid(),
    val title: String,
    val note: String = "",
    /** Когда напомнить (мс); для повторяющихся — ближайший раз. */
    val at: Long,
    /** none, daily, weekdays, weekly. */
    val repeat: String = "none",
    val done: Boolean = false,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
)

/** Попытка решения задачи (практика, мини-проверка или наблюдение наставника). */
@Entity(
    tableName = "attempts",
    indices = [Index("topic_id"), Index("at")],
)
data class AttemptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uid: String = newUid(),
    @ColumnInfo(name = "topic_id") val topicId: String,
    @ColumnInfo(name = "gen_id") val genId: String,
    val level: Int,
    val seed: Long,
    val correct: Boolean,
    val misconception: String? = null,
    /** "practice", "diagnostic" или "mentor". */
    val source: String,
    val at: Long,
    @ColumnInfo(name = "duration_ms") val durationMs: Long = 0L,
    @ColumnInfo(name = "recheck_at") val recheckAt: Long? = null,
    @ColumnInfo(name = "recheck_done") val recheckDone: Boolean = false,
)

/** Оценка освоения темы из модели знаний (BKT-lite). */
@Entity(tableName = "mastery")
data class MasteryEntity(
    @PrimaryKey @ColumnInfo(name = "topic_id") val topicId: String,
    val p: Double,
    val attempts: Int,
    val correct: Int,
    @ColumnInfo(name = "last_at") val lastAt: Long,
)

/** Локальный поисковый и смысловой индекс страницы тетради (бесплатный текстовый слой + кэш ИИ-выжимки). */
@Entity(
    tableName = "notebook_page_index",
    primaryKeys = ["notebook_id", "page_id"],
    indices = [Index("notebook_id"), Index("subject")],
)
data class NotebookPageIndexEntity(
    @ColumnInfo(name = "notebook_id") val notebookId: Long,
    @ColumnInfo(name = "page_id") val pageId: Long,
    @ColumnInfo(name = "page_number") val pageNumber: Int,
    @ColumnInfo(name = "notebook_title") val notebookTitle: String,
    val subject: String,
    @ColumnInfo(name = "local_sig") val localSig: Long,
    @ColumnInfo(name = "local_text") val localText: String,
    @ColumnInfo(name = "ai_sig") val aiSig: Long = 0L,
    @ColumnInfo(name = "ai_summary") val aiSummary: String = "",
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

fun newUid(): String = java.util.UUID.randomUUID().toString().replace("-", "")

data class ConversationSummary(
    val id: Long,
    val title: String,
    val subject: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "message_count") val messageCount: Int,
)

@Dao
interface ConversationDao {
    @Insert
    suspend fun insert(c: Conversation): Long

    @Query("SELECT * FROM conversations WHERE id = :id")
    suspend fun get(id: Long): Conversation?

    @Query("UPDATE conversations SET updated_at = :time WHERE id = :id")
    suspend fun touch(id: Long, time: Long)

    @Query("UPDATE conversations SET title = :title WHERE id = :id")
    suspend fun rename(id: Long, title: String)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM conversations")
    suspend fun deleteAll()

    @Query(
        "SELECT c.id, c.title, c.subject, c.updated_at, " +
            "(SELECT COUNT(*) FROM messages m WHERE m.conversation_id = c.id) AS message_count " +
            "FROM conversations c ORDER BY c.updated_at DESC",
    )
    fun observeSummaries(): Flow<List<ConversationSummary>>

    @Query("SELECT * FROM conversations ORDER BY updated_at DESC")
    suspend fun all(): List<Conversation>
}

@Dao
interface MessageDao {
    @Insert
    suspend fun insert(m: Message): Long

    @Query("UPDATE messages SET text = :text, is_error = :isError WHERE id = :id")
    suspend fun update(id: Long, text: String, isError: Boolean)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM messages")
    suspend fun deleteAll()

    @Query("SELECT * FROM messages WHERE conversation_id = :conversationId ORDER BY id")
    suspend fun forConversation(conversationId: Long): List<Message>

    /** Для поиска: все ответы и вопросы без ошибок, свежие первыми. */
    @Query("SELECT * FROM messages WHERE is_error = 0 ORDER BY id DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<Message>
}

@Dao
interface CleanNoteDao {
    @Insert
    suspend fun insert(n: CleanNoteEntity): Long

    @Query("SELECT * FROM clean_notes ORDER BY created_at DESC")
    fun observeAll(): Flow<List<CleanNoteEntity>>

    @Query("SELECT * FROM clean_notes WHERE id = :id")
    suspend fun get(id: Long): CleanNoteEntity?

    @Query("DELETE FROM clean_notes WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM clean_notes")
    suspend fun all(): List<CleanNoteEntity>

    @Query("SELECT * FROM clean_notes WHERE uid = :uid")
    suspend fun byUid(uid: String): CleanNoteEntity?

    @Update
    suspend fun update(n: CleanNoteEntity)
}

@Dao
interface CardDao {
    @Insert
    suspend fun insertAll(cards: List<CardEntity>)

    @Update
    suspend fun update(card: CardEntity)

    @Query("SELECT * FROM cards WHERE due_at <= :now ORDER BY box, due_at LIMIT :limit")
    suspend fun due(now: Long, limit: Int): List<CardEntity>

    @Query("SELECT COUNT(*) FROM cards WHERE due_at <= :now")
    fun observeDueCount(now: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM cards WHERE due_at <= :now")
    suspend fun dueCount(now: Long): Int

    @Query("SELECT COUNT(*) FROM cards")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM cards WHERE box >= :box")
    fun observeLearned(box: Int): Flow<Int>

    @Query("SELECT MIN(due_at) FROM cards WHERE due_at > :now")
    suspend fun nextDue(now: Long): Long?

    @Query("SELECT COUNT(*) FROM cards WHERE note_id = :noteId")
    fun observeForNote(noteId: Long): Flow<Int>

    @Query("DELETE FROM cards WHERE note_id = :noteId")
    suspend fun deleteForNote(noteId: Long)

    @Query("SELECT * FROM cards ORDER BY created_at DESC")
    suspend fun all(): List<CardEntity>

    @Query("DELETE FROM cards WHERE note_id IS NULL AND topic = :topic")
    suspend fun deleteLoose(topic: String)

    @Query("SELECT * FROM cards WHERE uid = :uid")
    suspend fun byUid(uid: String): CardEntity?

    @Query("DELETE FROM cards WHERE uid = :uid")
    suspend fun deleteUid(uid: String)
}

@Dao
interface ActivityDao {
    @Insert
    suspend fun insert(a: ActivityEntity)

    @Query("SELECT * FROM activity WHERE kind NOT IN ('mistake_detail', 'mistake_reviewed') ORDER BY at")
    fun observeAll(): Flow<List<ActivityEntity>>

    @Query("SELECT * FROM activity")
    suspend fun all(): List<ActivityEntity>

    @Query("SELECT * FROM activity WHERE kind IN ('mistake_detail', 'mistake_reviewed') AND at >= :since ORDER BY at DESC")
    fun observeMistakes(since: Long): Flow<List<ActivityEntity>>

    @Query("SELECT COUNT(*) FROM activity WHERE uid = :uid")
    suspend fun countUid(uid: String): Int

    @Query("DELETE FROM activity WHERE uid = :uid")
    suspend fun deleteUid(uid: String)
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders ORDER BY done, at")
    fun observeAll(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders")
    suspend fun all(): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE uid = :uid")
    suspend fun get(uid: String): ReminderEntity?

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun put(r: ReminderEntity)

    @Query("DELETE FROM reminders WHERE uid = :uid")
    suspend fun delete(uid: String)
}

@Dao
interface AttemptDao {
    @Insert
    suspend fun insert(a: AttemptEntity): Long

    @Query("SELECT * FROM attempts WHERE topic_id = :topicId ORDER BY at DESC")
    suspend fun forTopic(topicId: String): List<AttemptEntity>

    @Query("SELECT * FROM attempts WHERE correct = 0 AND recheck_done = 0 AND recheck_at IS NOT NULL AND recheck_at <= :now ORDER BY recheck_at ASC")
    suspend fun dueRechecks(now: Long): List<AttemptEntity>

    @Query("UPDATE attempts SET recheck_done = 1 WHERE id = :id")
    suspend fun markRecheckDone(id: Long)

    @Query("UPDATE attempts SET recheck_at = :nextAt WHERE id = :id")
    suspend fun rescheduleRecheck(id: Long, nextAt: Long)

    @Query("SELECT * FROM attempts WHERE at >= :since ORDER BY at DESC")
    suspend fun since(since: Long): List<AttemptEntity>

    @Query("SELECT * FROM attempts ORDER BY at DESC")
    fun observeAll(): Flow<List<AttemptEntity>>

    @Query("SELECT * FROM attempts WHERE misconception IS NOT NULL AND topic_id = :topicId")
    suspend fun misconceptionsForTopic(topicId: String): List<AttemptEntity>

    @Query("SELECT * FROM attempts WHERE misconception IS NOT NULL ORDER BY at DESC LIMIT :limit")
    suspend fun recentMisconceptions(limit: Int): List<AttemptEntity>

    @Query("DELETE FROM attempts")
    suspend fun deleteAll()
}

@Dao
interface MasteryDao {
    @Query("SELECT * FROM mastery")
    suspend fun all(): List<MasteryEntity>

    @Query("SELECT * FROM mastery")
    fun observeAll(): Flow<List<MasteryEntity>>

    @Query("SELECT * FROM mastery WHERE topic_id = :topicId")
    suspend fun get(topicId: String): MasteryEntity?

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun upsert(m: MasteryEntity)

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun upsertAll(list: List<MasteryEntity>)

    @Query("DELETE FROM mastery")
    suspend fun deleteAll()
}

@Dao
interface NotebookPageIndexDao {
    @Query("SELECT * FROM notebook_page_index ORDER BY updated_at DESC")
    suspend fun all(): List<NotebookPageIndexEntity>

    @Query("SELECT * FROM notebook_page_index WHERE notebook_id = :notebookId ORDER BY page_number ASC")
    suspend fun forNotebook(notebookId: Long): List<NotebookPageIndexEntity>

    @Query("SELECT * FROM notebook_page_index WHERE notebook_id != :excludeNotebookId ORDER BY updated_at DESC")
    suspend fun allExcluding(excludeNotebookId: Long): List<NotebookPageIndexEntity>

    @Query("SELECT * FROM notebook_page_index WHERE notebook_id = :notebookId AND page_id = :pageId")
    suspend fun get(notebookId: Long, pageId: Long): NotebookPageIndexEntity?

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: NotebookPageIndexEntity)

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<NotebookPageIndexEntity>)

    @Query("DELETE FROM notebook_page_index WHERE notebook_id = :notebookId")
    suspend fun deleteNotebook(notebookId: Long)

    @Query("DELETE FROM notebook_page_index WHERE notebook_id = :notebookId AND page_id = :pageId")
    suspend fun deletePage(notebookId: Long, pageId: Long)
}

@Database(
    entities = [
        Conversation::class,
        Message::class,
        CleanNoteEntity::class,
        CardEntity::class,
        ActivityEntity::class,
        ReminderEntity::class,
        AttemptEntity::class,
        MasteryEntity::class,
        NotebookPageIndexEntity::class,
    ],
    version = 5,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun conversations(): ConversationDao
    abstract fun messages(): MessageDao
    abstract fun cleanNotes(): CleanNoteDao
    abstract fun cards(): CardDao
    abstract fun activity(): ActivityDao
    abstract fun reminders(): ReminderDao
    abstract fun attempts(): AttemptDao
    abstract fun mastery(): MasteryDao
    abstract fun notebookPageIndex(): NotebookPageIndexDao

    companion object {
        /** Карточки и учебные события. История задач и чистовики при обновлении сохраняются. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `cards` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `note_id` INTEGER, " +
                        "`subject` TEXT NOT NULL, `topic` TEXT NOT NULL, `front` TEXT NOT NULL, `back` TEXT NOT NULL, " +
                        "`box` INTEGER NOT NULL, `due_at` INTEGER NOT NULL, `created_at` INTEGER NOT NULL, " +
                        "`reviews` INTEGER NOT NULL, `lapses` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `activity` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`kind` TEXT NOT NULL, `topic` TEXT NOT NULL, `errors` INTEGER NOT NULL, `at` INTEGER NOT NULL)",
                )
            }
        }

        /** Общие идентификаторы для синхронизации и напоминания. Старые записи получают случайный uid. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                for (t in listOf("clean_notes", "cards", "activity")) {
                    db.execSQL("ALTER TABLE `$t` ADD COLUMN `uid` TEXT NOT NULL DEFAULT ''")
                    db.execSQL("UPDATE `$t` SET `uid` = lower(hex(randomblob(16))) WHERE `uid` = ''")
                }
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `reminders` (`uid` TEXT NOT NULL, `title` TEXT NOT NULL, `note` TEXT NOT NULL, " +
                        "`at` INTEGER NOT NULL, `repeat` TEXT NOT NULL, `done` INTEGER NOT NULL, `created_at` INTEGER NOT NULL, PRIMARY KEY(`uid`))",
                )
            }
        }

        /** Таблицы карты знаний (mastery) и истории попыток (attempts). */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `attempts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `uid` TEXT NOT NULL, " +
                        "`topic_id` TEXT NOT NULL, `gen_id` TEXT NOT NULL, `level` INTEGER NOT NULL, `seed` INTEGER NOT NULL, " +
                        "`correct` INTEGER NOT NULL, `misconception` TEXT, `source` TEXT NOT NULL, `at` INTEGER NOT NULL, " +
                        "`duration_ms` INTEGER NOT NULL, `recheck_at` INTEGER, `recheck_done` INTEGER NOT NULL)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_attempts_topic_id` ON `attempts` (`topic_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_attempts_at` ON `attempts` (`at`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `mastery` (`topic_id` TEXT NOT NULL, `p` REAL NOT NULL, " +
                        "`attempts` INTEGER NOT NULL, `correct` INTEGER NOT NULL, `last_at` INTEGER NOT NULL, PRIMARY KEY(`topic_id`))",
                )
            }
        }

        /** Таблица локального и смыслового индекса страниц тетрадей (поиск + память предмета RAG). */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `notebook_page_index` (" +
                        "`notebook_id` INTEGER NOT NULL, `page_id` INTEGER NOT NULL, `page_number` INTEGER NOT NULL, " +
                        "`notebook_title` TEXT NOT NULL, `subject` TEXT NOT NULL, `local_sig` INTEGER NOT NULL, " +
                        "`local_text` TEXT NOT NULL, `ai_sig` INTEGER NOT NULL, `ai_summary` TEXT NOT NULL, " +
                        "`updated_at` INTEGER NOT NULL, PRIMARY KEY(`notebook_id`, `page_id`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_notebook_page_index_notebook_id` ON `notebook_page_index` (`notebook_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_notebook_page_index_subject` ON `notebook_page_index` (`subject`)")
            }
        }

        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, DB_NAME)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                .build()

        const val DB_NAME = "nastavnik.db"
    }
}
