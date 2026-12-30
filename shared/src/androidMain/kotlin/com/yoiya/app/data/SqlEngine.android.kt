package com.yoiya.app.data

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteStatement
import java.io.File

private class AndroidSqlRow(private val cursor: Cursor) : SqlRow {
    override fun getString(index: Int): String? =
        if (cursor.isNull(index)) null else cursor.getString(index)

    override fun getInt(index: Int): Int =
        if (cursor.isNull(index)) 0 else cursor.getInt(index)

    override fun getLong(index: Int): Long =
        if (cursor.isNull(index)) 0L else cursor.getLong(index)
}

private class AndroidSqlPreparedStatement(private val stmt: SQLiteStatement) : SqlPreparedStatement {
    override fun clearBindings() = stmt.clearBindings()
    override fun bindString(index: Int, value: String) = stmt.bindString(index, value)
    override fun bindLong(index: Int, value: Long) = stmt.bindLong(index, value)
    override fun bindNull(index: Int) = stmt.bindNull(index)
    override fun executeInsert(): Long = stmt.executeInsert()
    override fun close() = stmt.close()
}

private class AndroidSqlEngine(private val db: SQLiteDatabase) : SqlEngine {
    override fun exec(sql: String, args: List<Any?>): Int {
        val trimmed = sql.trimStart()
        val upper = trimmed.take(12).uppercase()
        if (upper.startsWith("PRAGMA")) {
            db.rawQuery(sql, null).use { it.moveToFirst() }
            return 0
        }
        if (args.isEmpty()) {
            db.execSQL(sql)
            return 0
        }
        val isMutation = upper.startsWith("UPDATE") || upper.startsWith("DELETE") || upper.startsWith("INSERT")
        return db.compileStatement(sql).use { stmt ->
            args.forEachIndexed { idx, value ->
                val bindIdx = idx + 1
                when (value) {
                    null -> stmt.bindNull(bindIdx)
                    is Boolean -> stmt.bindLong(bindIdx, if (value) 1L else 0L)
                    is Int -> stmt.bindLong(bindIdx, value.toLong())
                    is Long -> stmt.bindLong(bindIdx, value)
                    is Double -> stmt.bindDouble(bindIdx, value)
                    is Float -> stmt.bindDouble(bindIdx, value.toDouble())
                    is Number -> stmt.bindLong(bindIdx, value.toLong())
                    else -> stmt.bindString(bindIdx, value.toString())
                }
            }
            if (isMutation) {
                stmt.executeUpdateDelete()
            } else {
                stmt.execute()
                0
            }
        }
    }

    override fun <T> query(sql: String, args: List<Any?>, mapper: (SqlRow) -> T): List<T> {
        val strArgs = if (args.isEmpty()) null else Array(args.size) { i ->
            when (val v = args[i]) {
                null -> ""
                is Boolean -> if (v) "1" else "0"
                else -> v.toString()
            }
        }
        val out = mutableListOf<T>()
        db.rawQuery(sql, strArgs).use { c ->
            val row = AndroidSqlRow(c)
            while (c.moveToNext()) {
                out.add(mapper(row))
            }
        }
        return out
    }

    override fun <T> inTransaction(block: () -> T): T {
        db.beginTransaction()
        return try {
            val res = block()
            db.setTransactionSuccessful()
            res
        } finally {
            db.endTransaction()
        }
    }

    override fun prepare(sql: String): SqlPreparedStatement =
        AndroidSqlPreparedStatement(db.compileStatement(sql))

    override fun close() {
        try {
            db.close()
        } catch (_: Throwable) {
        }
    }
}

actual fun openSqlEngine(dbFile: File): SqlEngine {
    dbFile.parentFile?.mkdirs()
    val db = SQLiteDatabase.openOrCreateDatabase(dbFile, null).also { database ->
        try {
            // Avoid Android FUSE mmap (-shm) errors
            database.rawQuery("PRAGMA journal_mode = DELETE;", null).use { it.moveToFirst() }
        } catch (_: Throwable) {
        }
        database.execSQL("PRAGMA foreign_keys = ON;")
        database.execSQL("PRAGMA synchronous = NORMAL;")
    }
    return AndroidSqlEngine(db)
}
