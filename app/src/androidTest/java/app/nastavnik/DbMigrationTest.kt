package app.nastavnik

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.nastavnik.data.AppDatabase
import app.nastavnik.data.AttemptEntity
import app.nastavnik.data.CardEntity
import app.nastavnik.data.Conversation
import app.nastavnik.data.MasteryEntity
import app.nastavnik.data.NotebookPageIndexEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

/** Обновление с версий 1 и 3: задачи сохраняются, новые таблицы создаются как ждёт Room. */
@RunWith(AndroidJUnit4::class)
class DbMigrationTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun migratesFromVersion1KeepingHistory() = runBlocking<Unit> {
        val name = "migration-test.db"
        ctx.deleteDatabase(name)
        fun open() = Room.databaseBuilder(ctx, AppDatabase::class.java, name)
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5,
            )
            .build()

        // Свежая база, затем «откатываем» её к версии 1: таблиц карточек, событий, напоминаний, карты знаний и индекса страниц ещё нет.
        val fresh = open()
        val id = fresh.conversations().insert(Conversation(title = "Пределы", subject = "", createdAt = 1, updatedAt = 1))
        fresh.close()
        SQLiteDatabase.openDatabase(ctx.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            db.execSQL("DROP TABLE cards")
            db.execSQL("DROP TABLE activity")
            db.execSQL("DROP TABLE reminders")
            db.execSQL("DROP TABLE attempts")
            db.execSQL("DROP TABLE mastery")
            db.execSQL("DROP TABLE notebook_page_index")
            db.execSQL("ALTER TABLE clean_notes DROP COLUMN uid")
            db.version = 1
        }

        // Room проверяет схему после миграции и упадёт, если таблицы не совпадут с сущностями.
        val migrated = open()
        assertNotNull("история пропала", migrated.conversations().get(id))
        migrated.cards().insertAll(listOf(CardEntity(noteId = null, subject = "", topic = "Т", front = "В", back = "О", dueAt = 0, createdAt = 0)))
        val due = migrated.cards().due(System.currentTimeMillis(), 10)
        assertEquals(1, due.size)
        // У карточки — общий для устройств идентификатор, напоминания есть.
        assertEquals(32, due.single().uid.length)
        migrated.reminders().put(app.nastavnik.data.ReminderEntity(title = "Лаба", at = 1))
        assertEquals("Лаба", migrated.reminders().all().single().title)
        migrated.mastery().upsert(MasteryEntity("linear_equations", 0.75, 2, 2, 100L))
        assertEquals(0.75, migrated.mastery().get("linear_equations")!!.p, 1e-6)
        migrated.close()
        ctx.deleteDatabase(name)
    }

    @Test
    fun migratesFromVersion3To4KeepingData() = runBlocking<Unit> {
        val name = "migration-v3-v4.db"
        ctx.deleteDatabase(name)
        fun open() = Room.databaseBuilder(ctx, AppDatabase::class.java, name)
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5,
            )
            .build()

        val fresh = open()
        val id = fresh.conversations().insert(Conversation(title = "Квадратные уравнения", subject = "Алгебра", createdAt = 2, updatedAt = 2))
        fresh.close()
        SQLiteDatabase.openDatabase(ctx.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            db.execSQL("DROP TABLE attempts")
            db.execSQL("DROP TABLE mastery")
            db.execSQL("DROP TABLE notebook_page_index")
            db.version = 3
        }

        val migrated = open()
        assertNotNull("история пропала после миграции 3->4", migrated.conversations().get(id))
        migrated.attempts().insert(
            AttemptEntity(topicId = "quadratic_equations", genId = "quad_eq", level = 1, seed = 42L, correct = false, misconception = "vieta_sign", source = "practice", at = 500L),
        )
        assertEquals(1, migrated.attempts().forTopic("quadratic_equations").size)
        migrated.close()
        ctx.deleteDatabase(name)
    }

    @Test
    fun migratesFromVersion4To5KeepingData() = runBlocking<Unit> {
        val name = "migration-v4-v5.db"
        ctx.deleteDatabase(name)
        fun open() = Room.databaseBuilder(ctx, AppDatabase::class.java, name)
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5,
            )
            .build()

        val fresh = open()
        val id = fresh.conversations().insert(Conversation(title = "Интегралы", subject = "Матанализ", createdAt = 3, updatedAt = 3))
        fresh.mastery().upsert(MasteryEntity("integrals", 0.6, 3, 2, 300L))
        fresh.close()
        SQLiteDatabase.openDatabase(ctx.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            db.execSQL("DROP TABLE notebook_page_index")
            db.version = 4
        }

        val migrated = open()
        assertNotNull("история пропала после миграции 4->5", migrated.conversations().get(id))
        assertEquals(0.6, migrated.mastery().get("integrals")!!.p, 1e-6)
        migrated.notebookPageIndex().upsert(
            NotebookPageIndexEntity(
                notebookId = 10L,
                pageId = 20L,
                pageNumber = 1,
                notebookTitle = "Лекция 4",
                subject = "Матанализ",
                localSig = 123L,
                localText = "Теорема Ролля",
                aiSig = 456L,
                aiSummary = "Доказательство теоремы Ролля и Лагранжа",
                updatedAt = 999L,
            ),
        )
        val stored = migrated.notebookPageIndex().get(10L, 20L)
        assertNotNull("индекс страницы не сохранился после миграции 4->5", stored)
        assertEquals("Доказательство теоремы Ролля и Лагранжа", stored!!.aiSummary)
        migrated.close()
        ctx.deleteDatabase(name)
    }
}
