package website.rubiks.runiyomi.library

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import website.rubiks.runiyomi.db.RuniyomiDatabase

fun openPhoneDatabase(context: Context, name: String = "library.db"): RuniyomiDatabase {
    val callback = object : AndroidSqliteDriver.Callback(RuniyomiDatabase.Schema) {
        override fun onConfigure(db: SupportSQLiteDatabase) {
            db.setForeignKeyConstraintsEnabled(true)
            db.enableWriteAheadLogging()
        }
    }
    return RuniyomiDatabase(AndroidSqliteDriver(RuniyomiDatabase.Schema, context, name, callback = callback))
}
