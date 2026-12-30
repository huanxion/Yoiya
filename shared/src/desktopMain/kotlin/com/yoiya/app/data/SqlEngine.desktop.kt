package com.yoiya.app.data

import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.Types

private class JvmSqlRow(private val rs: ResultSet) : SqlRow {
    override fun getString(index: Int): String? = rs.getString(index + 1)

    override fun getInt(index: Int): Int {
        val v = rs.getInt(index + 1)
        return if (rs.wasNull()) 0 else v
    }

    override fun getLong(index: Int): Long {
        val v = rs.getLong(index + 1)
        return if (rs.wasNull()) 0L else v
    }
}

private class JvmSqlPreparedStatement(private val ps: PreparedStatement) : SqlPreparedStatement {
    override fun clearBindings() = ps.clearParameters()
    override fun bindString(index: Int, value: String) = ps.setString(index, value)
    override fun bindLong(index: Int, value: Long) = ps.setLong(index, value)
    override fun bindNull(index: Int) = ps.setNull(index, Types.NULL)
    override fun executeInsert(): Long {
        ps.executeUpdate()
        return 0L
    }

    override fun close() = ps.close()
}

private class JvmSqlEngine(private val conn: Connection) : SqlEngine {
    private var txDepth = 0

    override fun exec(sql: String, args: List<Any?>): Int {
        val trimmed = sql.trimStart()
        val upper = trimmed.take(12).uppercase()
        if (upper.startsWith("PRAGMA")) {
            conn.createStatement().use { st ->
                st.execute(sql)
            }
            return 0
        }
        return if (args.isEmpty()) {
            conn.createStatement().use { st ->
                if (st.execute(sql)) 0 else st.updateCount.coerceAtLeast(0)
            }
        } else {
            conn.prepareStatement(sql).use { ps ->
                bindAll(ps, args)
                ps.executeUpdate().coerceAtLeast(0)
            }
        }
    }

    override fun <T> query(sql: String, args: List<Any?>, mapper: (SqlRow) -> T): List<T> {
        val out = mutableListOf<T>()
        conn.prepareStatement(sql).use { ps ->
            bindAll(ps, args)
            ps.executeQuery().use { rs ->
                val row = JvmSqlRow(rs)
                while (rs.next()) {
                    out.add(mapper(row))
                }
            }
        }
        return out
    }

    override fun <T> inTransaction(block: () -> T): T {
        if (txDepth > 0) {
            txDepth++
            return try {
                block()
            } finally {
                txDepth--
            }
        }
        val prevAuto = conn.autoCommit
        conn.autoCommit = false
        txDepth = 1
        return try {
            val res = block()
            conn.commit()
            res
        } catch (err: Throwable) {
            try {
                conn.rollback()
            } catch (_: Throwable) {
            }
            throw err
        } finally {
            txDepth = 0
            try {
                conn.autoCommit = prevAuto
            } catch (_: Throwable) {
            }
        }
    }

    override fun prepare(sql: String): SqlPreparedStatement =
        JvmSqlPreparedStatement(conn.prepareStatement(sql))

    override fun close() {
        try {
            conn.close()
        } catch (_: Throwable) {
        }
    }

    private fun bindAll(ps: PreparedStatement, args: List<Any?>) {
        args.forEachIndexed { idx, value ->
            val i = idx + 1
            when (value) {
                null -> ps.setNull(i, Types.NULL)
                is Boolean -> ps.setInt(i, if (value) 1 else 0)
                is Int -> ps.setInt(i, value)
                is Long -> ps.setLong(i, value)
                is Double -> ps.setDouble(i, value)
                is Float -> ps.setFloat(i, value)
                is Number -> ps.setLong(i, value.toLong())
                else -> ps.setString(i, value.toString())
            }
        }
    }
}

actual fun openSqlEngine(dbFile: File): SqlEngine {
    dbFile.parentFile?.mkdirs()
    Class.forName("org.sqlite.JDBC")
    val conn = DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}")
    conn.createStatement().use { st ->
        st.execute("PRAGMA journal_mode = WAL;")
        st.execute("PRAGMA busy_timeout = 5000;")
        st.execute("PRAGMA foreign_keys = ON;")
        st.execute("PRAGMA synchronous = NORMAL;")
    }
    return JvmSqlEngine(conn)
}
