package com.yoiya.app.data

import java.io.File

interface SqlRow {
    fun getString(index: Int): String?
    fun getInt(index: Int): Int
    fun getLong(index: Int): Long
}

/**
 * Cross-platform prepared statement with 1-based parameter indices
 * (matching both Android SQLiteStatement and JDBC PreparedStatement).
 */
interface SqlPreparedStatement : AutoCloseable {
    fun clearBindings()
    fun bindString(index: Int, value: String)
    fun bindLong(index: Int, value: Long)
    fun bindNull(index: Int)
    fun executeInsert(): Long
}

interface SqlEngine : AutoCloseable {
    fun exec(sql: String, args: List<Any?> = emptyList()): Int
    fun <T> query(sql: String, args: List<Any?> = emptyList(), mapper: (SqlRow) -> T): List<T>
    fun <T> inTransaction(block: () -> T): T
    fun prepare(sql: String): SqlPreparedStatement
}

expect fun openSqlEngine(dbFile: File): SqlEngine
