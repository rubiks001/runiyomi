package website.rubiks.runiyomi.library

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import website.rubiks.runiyomi.db.RuniyomiDatabase
import java.io.File
import java.util.Properties

fun openDesktopDatabase(file: File): RuniyomiDatabase {
    val settings = Properties().apply {
        put("foreign_keys", "true")
        put("journal_mode", "WAL")
        put("synchronous", "NORMAL")
    }
    return RuniyomiDatabase(JdbcSqliteDriver("jdbc:sqlite:${file.absolutePath}", settings, RuniyomiDatabase.Schema))
}
