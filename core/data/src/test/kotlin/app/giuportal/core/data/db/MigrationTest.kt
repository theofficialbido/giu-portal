package app.giuportal.core.data.db

import androidx.sqlite.db.SupportSQLiteDatabase
import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.DriverManager

/** Runs the migrations on a real SQLite database made from the exported schemas in `core/data/schemas`. */
class MigrationTest {
    /** Table name to its CREATE statement, as Room exported it for [version]. */
    private fun schema(version: Int): Map<String, String> {
        val file = File("schemas/${GiuDatabase::class.java.name}/$version.json")
        val database = Json.parseToJsonElement(file.readText()).member("database")
        return database.member("entities").jsonArray.associate { entity ->
            val table = entity.member("tableName").jsonPrimitive.content
            val sql = entity.member("createSql").jsonPrimitive.content
            table to sql.replace("\${TABLE_NAME}", table)
        }
    }

    private fun JsonElement.member(name: String): JsonElement = jsonObject.getValue(name)

    private fun database(version: Int): Connection =
        DriverManager.getConnection("jdbc:sqlite::memory:").also { db ->
            schema(version).values.forEach { db.execute(it) }
        }

    private fun Connection.execute(sql: String) {
        createStatement().use { it.execute(sql) }
    }

    private fun Connection.rows(sql: String): List<List<Any?>> =
        createStatement().use { statement ->
            statement.executeQuery(sql).use { result ->
                buildList {
                    while (result.next()) add((1..result.metaData.columnCount).map(result::getObject))
                }
            }
        }

    /** The one call the migrations make, sent to [db]. */
    private fun support(db: Connection): SupportSQLiteDatabase =
        Proxy.newProxyInstance(
            javaClass.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
        ) { _, method, args ->
            check(method.name == "execSQL" && args.size == 1) { "unexpected call: ${method.name}" }
            db.execute(args[0] as String)
        } as SupportSQLiteDatabase

    @Test
    fun `version 1 becomes version 2 with the user's data intact`() {
        database(1).use { db ->
            db.execute("INSERT INTO schedule_edit VALUES ('MONDAY', 2, 'Study group', 'B1.02', 0)")
            db.execute("INSERT INTO cms_opened VALUES ('item-1', 1700000000000)")

            GiuDatabase.MIGRATION_1_2.migrate(support(db))

            assertThat(db.rows("SELECT * FROM schedule_edit"))
                .containsExactly(listOf("MONDAY", 2, "Study group", "B1.02", 0, null, null, null))
            assertThat(db.rows("SELECT itemId FROM cms_opened")).containsExactly(listOf("item-1"))
            database(2).use { fresh ->
                schema(2).keys.forEach { table ->
                    // Name, type, NOT NULL, default and primary key of each column: what Room checks on opening.
                    val columns = "SELECT name, type, \"notnull\", dflt_value, pk FROM pragma_table_info('$table')"
                    assertThat(db.rows(columns)).containsExactlyElementsIn(fresh.rows(columns))
                }
            }
        }
    }
}
