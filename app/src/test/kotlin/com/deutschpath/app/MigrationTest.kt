package com.deutschpath.app

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.deutschpath.core.data.db.DeutschPathDatabase
import com.deutschpath.core.data.db.RoleplayCompletionEntity
import com.deutschpath.core.data.db.UserStatsEntity
import com.deutschpath.core.data.di.DataProvidesModule
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** An update of the app must not cost the learner anything. Each old database is built from the schema of its version. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private var updated: DeutschPathDatabase? = null

    @After
    fun closeDatabase() {
        updated?.close()
        context.deleteDatabase(DB_NAME)
    }

    @Test
    fun `an update from version 1 keeps everything`() = updateKeepsEverything(from = 1)

    @Test
    fun `an update from version 2 keeps everything`() = updateKeepsEverything(from = 2)

    @Test
    fun `an update from version 3 keeps everything`() = updateKeepsEverything(from = 3)

    @Test
    fun `an update from version 4 keeps everything`() = updateKeepsEverything(from = 4)

    private fun updateKeepsEverything(from: Int) = runBlocking {
        val schema = schemaOf(from)
        lateinit var before: Map<String, List<String>>
        createOldDatabase(schema) { old ->
            schema.entities.forEach { table -> repeat(2) { row -> old.add(table, row) } }
            before = schema.rows { old.rawQuery(it, null) }
        }
        assertEquals("rows in each table", setOf(2), before.values.map { it.size }.toSet())

        val db = update()

        val after = schema.rows { db.openHelper.readableDatabase.query(it) }
        before.forEach { (table, rows) -> assertEquals(table, rows, after[table]) }
        assertEquals(emptyList<RoleplayCompletionEntity>(), db.progressDao().getRoleplayCompletionsOnce())
        assertEquals("id 1", db.progressDao().getUserStatsOnce()?.lastNewLessonId)
    }

    @Test
    fun `the learner's place is the lesson of the latest day`() = runBlocking {
        createVersion4(completions = listOf("u6_words" to 100L, "u4h_l1" to 101L, "u8_l4" to 99L))

        assertEquals("u4h_l1", update().progressDao().getUserStatsOnce()?.lastNewLessonId)
    }

    @Test
    fun `of the same day it is the lesson furthest along the path`() = runBlocking {
        createVersion4(completions = listOf("u8_l4", "u6_hello", "u6_review", "u6_words", "u4_l1", "u4h_l1").map { it to 100L })

        assertEquals("u6_review", update().progressDao().getUserStatsOnce()?.lastNewLessonId)
    }

    @Test
    fun `a lesson that is not installed is not the place`() = runBlocking {
        createVersion4(completions = listOf("u4_l1" to 100L, "u16_l1" to 101L))

        assertEquals("u4_l1", update().progressDao().getUserStatsOnce()?.lastNewLessonId)
    }

    @Test
    fun `a learner who only finished lessons has no stats yet and gets them with the place`() = runBlocking {
        createVersion4(completions = listOf("u4_l1" to 100L), hasStats = false)

        assertEquals(UserStatsEntity(lastNewLessonId = "u4_l1"), update().progressDao().getUserStatsOnce())
    }

    @Test
    fun `without a finished lesson there is no place`() = runBlocking {
        createVersion4(completions = emptyList())

        val stats = update().progressDao().getUserStatsOnce()
        assertEquals(0, stats?.id)
        assertNull(stats?.lastNewLessonId)
    }

    @Test
    fun `without an installed finished lesson no stats are made up`() = runBlocking {
        createVersion4(completions = listOf("u16_l1" to 100L), hasStats = false)

        assertNull(update().progressDao().getUserStatsOnce())
    }

    private fun update(): DeutschPathDatabase =
        DataProvidesModule.createDatabase(context, DB_NAME).also { updated = it }

    /** Installed lessons whose ids do not sort in the order of the path, and these [completions] by day. */
    private fun createVersion4(completions: List<Pair<String, Long>>, hasStats: Boolean = true) {
        val schema = schemaOf(4)
        createOldDatabase(schema) { old ->
            listOf("unit_4_home" to 4, "unit_4" to 5, "unit_8" to 8, "unit_6" to 9).forEach { (id, orderIndex) ->
                old.add(schema.table("units"), 0, "id" to id, "orderIndex" to orderIndex)
            }
            listOf(
                Triple("u4h_l1", "unit_4_home", 1),
                Triple("u4_l1", "unit_4", 1),
                Triple("u8_l4", "unit_8", 4),
                Triple("u6_hello", "unit_6", 1),
                Triple("u6_review", "unit_6", 3),
                Triple("u6_words", "unit_6", 2),
            ).forEach { (id, unitId, orderIndex) ->
                old.add(schema.table("lessons"), 0, "id" to id, "unitId" to unitId, "orderIndex" to orderIndex)
            }
            completions.forEach { (lessonId, day) ->
                old.add(schema.table("lesson_completions"), 0, "lessonId" to lessonId, "lastCompletedEpochDay" to day)
            }
            if (hasStats) old.add(schema.table("user_stats"), 0)
        }
    }

    private fun createOldDatabase(schema: Schema, fill: (SQLiteDatabase) -> Unit) {
        context.openOrCreateDatabase(DB_NAME, Context.MODE_PRIVATE, null).use { old ->
            schema.entities.forEach { table ->
                (listOf(table.createSql) + table.indices.map { it.createSql }).forEach { sql ->
                    old.execSQL(sql.replace("\${TABLE_NAME}", table.tableName))
                }
            }
            schema.setupQueries.forEach { old.execSQL(it) }
            old.version = schema.version
            fill(old)
        }
    }

    /** Adds a row with a value in every column. In row 1, the columns that can be empty are empty. */
    private fun SQLiteDatabase.add(table: Table, row: Int, vararg values: Pair<String, Any>) {
        val given = values.toMap()
        val content = ContentValues()
        table.fields.forEachIndexed { index, column ->
            val name = column.columnName
            when (val value = given[name] ?: column.sample(index, row)) {
                null -> content.putNull(name)
                is String -> content.put(name, value)
                is Double -> content.put(name, value)
                is Number -> content.put(name, value.toLong())
            }
        }
        insertOrThrow(table.tableName, null, content)
    }

    /** All ids in row n are the same, so that a completion in row n belongs to the lesson and the unit in row n. */
    private fun Column.sample(index: Int, row: Int): Any? = when {
        !notNull && row == 1 -> null
        affinity == "TEXT" -> if (columnName.endsWith("id", ignoreCase = true)) "id $row" else "$columnName $row"
        affinity == "REAL" -> index + row + 0.5
        else -> index * 100 + row
    }

    /** Every old column of every row, as SQL text, which tells 1 from '1' and from NULL. */
    private fun Schema.rows(query: (String) -> Cursor): Map<String, List<String>> = entities.associate { table ->
        val columns = table.fields.joinToString(" || ', ' || ") { "quote(`${it.columnName}`)" }
        table.tableName to query("SELECT $columns FROM `${table.tableName}` ORDER BY 1").use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
        }
    }

    private fun schemaOf(version: Int): Schema {
        val file = File("../core/data/schemas/${DeutschPathDatabase::class.java.name}/$version.json")
        return DataProvidesModule.provideJson().decodeFromString<SchemaFile>(file.readText()).database
    }

    @Serializable
    private class SchemaFile(val database: Schema)

    @Serializable
    private class Schema(val version: Int, val entities: List<Table>, val setupQueries: List<String>) {
        fun table(name: String): Table = entities.single { it.tableName == name }
    }

    @Serializable
    private class Table(
        val tableName: String,
        val createSql: String,
        val fields: List<Column>,
        val indices: List<Index> = emptyList(),
    )

    @Serializable
    private class Column(val columnName: String, val affinity: String, val notNull: Boolean = false)

    @Serializable
    private class Index(val createSql: String)

    private companion object {
        const val DB_NAME = "migration_test.db"
    }
}
