package io.github.sjbrown.lineupwatch

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.database.sqlite.transaction
import io.github.sjbrown.lineupwatch.core.Schedule
import io.github.sjbrown.lineupwatch.core.State
import io.github.sjbrown.lineupwatch.portal.LogEntry
import io.github.sjbrown.lineupwatch.portal.SavedLogin
import java.time.Duration
import kotlin.random.Random
import kotlinx.serialization.json.Json

/** Keeps the state, the encrypted login and the log on the phone. */
class Store(context: Context, private val vault: Vault) : SQLiteOpenHelper(context, "lineupwatch.db", null, 1) {
    private val json = Json { ignoreUnknownKeys = true }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE saved (name TEXT PRIMARY KEY, value BLOB NOT NULL)")
        // keep: the requests and responses must outlive the next check.
        db.execSQL("CREATE TABLE checks (id INTEGER PRIMARY KEY, time INTEGER NOT NULL, keep INTEGER NOT NULL, entry TEXT NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun readState(): State {
        read(STATE)?.let { return json.decodeFromString(it.decodeToString()) }
        // Picked once, so this phone always checks at the same second.
        return State(schedule = Schedule(staggerSeconds = Random.nextInt(0, 46))).also(::saveState)
    }

    fun saveState(state: State) = save(STATE, json.encodeToString(state).encodeToByteArray())

    fun readLogin(): SavedLogin? = read(LOGIN)?.let(vault::decrypt)?.let { json.decodeFromString(it) }

    fun saveLogin(login: SavedLogin?) {
        if (login == null) writableDatabase.delete("saved", "name = ?", arrayOf(LOGIN))
        else save(LOGIN, vault.encrypt(json.encodeToString(login)))
    }

    /** Saves the result of a check all at once, so the log always explains the state. */
    fun saveCheck(before: State, after: State, login: SavedLogin?, entry: LogEntry) {
        val isSuccess = after.lastSuccess?.id == entry.id
        val isChange = after.unseenChange?.id == entry.id
        writableDatabase.transaction {
            saveState(after)
            if (login != null) saveLogin(login)
            insertWithOnConflict("checks", null, ContentValues().apply {
                put("id", entry.id)
                put("time", entry.finishedAt.toEpochMilli())
                put("keep", if (isChange || !isSuccess) 1 else 0)
                put("entry", json.encodeToString(entry))
            }, SQLiteDatabase.CONFLICT_REPLACE)
            if (isChange) keep(before.lastSuccess?.id) else if (isSuccess) dropOldDetails(entry.id)
            delete(
                "checks", "time < ? AND id NOT IN (?, ?)",
                arrayOf(
                    entry.finishedAt.minus(KEEP_LOG).toEpochMilli().toString(),
                    (after.lastSuccess?.id ?: 0).toString(),
                    (after.unseenChange?.id ?: 0).toString(),
                ),
            )
        }
    }

    /** Oldest first. */
    fun readLog(): List<LogEntry> = entries("SELECT entry FROM checks ORDER BY id")

    private fun keep(id: Long?) {
        if (id != null) writableDatabase.execSQL("UPDATE checks SET keep = 1 WHERE id = ?", arrayOf(id))
    }

    /** Responses are large, so an ordinary check keeps its own only until the next one. */
    private fun dropOldDetails(newest: Long) {
        for (entry in entries("SELECT entry FROM checks WHERE keep = 0 AND id < $newest AND entry NOT LIKE '%\"exchanges\":[]}'")) {
            val values = ContentValues().apply { put("entry", json.encodeToString(entry.copy(exchanges = emptyList()))) }
            writableDatabase.update("checks", values, "id = ?", arrayOf(entry.id.toString()))
        }
    }

    private fun entries(query: String): List<LogEntry> = readableDatabase.rawQuery(query, null).use { rows ->
        buildList { while (rows.moveToNext()) add(json.decodeFromString<LogEntry>(rows.getString(0))) }
    }

    private fun read(name: String): ByteArray? =
        readableDatabase.rawQuery("SELECT value FROM saved WHERE name = ?", arrayOf(name)).use {
            if (it.moveToFirst()) it.getBlob(0) else null
        }

    private fun save(name: String, value: ByteArray) {
        val values = ContentValues().apply { put("name", name); put("value", value) }
        writableDatabase.insertWithOnConflict("saved", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private companion object {
        const val STATE = "state"
        const val LOGIN = "login"
        val KEEP_LOG: Duration = Duration.ofDays(2)
    }
}
