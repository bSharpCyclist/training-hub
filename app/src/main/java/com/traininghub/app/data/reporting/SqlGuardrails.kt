package com.traininghub.app.data.reporting

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Strict read-only SQLite guardrail for Gemini-generated analytical queries.
 * Runs in front of an air-gapped in-memory SQLite DB with `PRAGMA query_only = ON`
 * as defense-in-depth.
 */
object SqlGuardrails {
    const val MAX_QUERY_ROWS = 200
    const val MAX_JSON_RESULT_CHARS = 24_000
    const val QUERY_TIMEOUT_MS = 5_000L

    private val FORBIDDEN_KEYWORDS = setOf(
        "INSERT",
        "UPDATE",
        "DELETE",
        "DROP",
        "ALTER",
        "CREATE",
        "REPLACE",
        "ATTACH",
        "DETACH",
        "PRAGMA",
        "VACUUM",
        "REINDEX",
        "TRIGGER",
        "LOAD_EXTENSION"
    )

    private val WORD_REGEX = Regex("\\b([A-Za-z_][A-Za-z0-9_]*)\\b")

    /**
     * Validates that [rawSql] is a single read-only SELECT or WITH (CTE) query.
     * Comments and single-quoted string literals are masked before keyword inspection so values
     * such as `WHERE exercise_notes LIKE '%drop%'` do not trigger false positives.
     */
    fun validateReadOnlySelect(rawSql: String): Result<String> {
        val trimmed = rawSql.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("SQL query cannot be empty."))
        }

        // Remove optional single trailing semicolon after stripping comments/whitespace check.
        val sanitizedNoComments = stripCommentsAndMaskLiterals(trimmed)
        val trimmedSanitized = sanitizedNoComments.trim()
        if (trimmedSanitized.isEmpty()) {
            return Result.failure(IllegalArgumentException("SQL query cannot be empty."))
        }

        // Reject multi-statement queries (allow only one optional trailing ';').
        val withoutTrailingSemi = trimmedSanitized.removeSuffix(";").trim()
        if (withoutTrailingSemi.contains(';')) {
            return Result.failure(
                IllegalArgumentException("Only a single SQL statement is allowed (semicolons inside queries are rejected).")
            )
        }

        val firstWord = WORD_REGEX.find(withoutTrailingSemi)?.groupValues?.get(1)?.uppercase()
        if (firstWord != "SELECT" && firstWord != "WITH") {
            return Result.failure(
                IllegalArgumentException("Only read-only SELECT or WITH (CTE) queries are permitted.")
            )
        }

        for (match in WORD_REGEX.findAll(withoutTrailingSemi)) {
            val token = match.groupValues[1].uppercase()
            if (token in FORBIDDEN_KEYWORDS) {
                return Result.failure(
                    IllegalArgumentException("Forbidden SQL keyword '$token' is not permitted in read-only reports.")
                )
            }
        }

        // Return original trimmed SQL minus an optional trailing semicolon (and keeping literals intact).
        val cleanOriginal = trimmed.trimEnd().let { s ->
            if (s.endsWith(";")) s.dropLast(1).trimEnd() else s
        }
        return Result.success(cleanOriginal)
    }

    /**
     * Replaces SQL line/block comments with spaces and replaces single-quoted string literal
     * contents with empty quotes (`''`) so keyword scanning ignores literal text and comments.
     */
    internal fun stripCommentsAndMaskLiterals(sql: String): String {
        val out = StringBuilder(sql.length)
        var i = 0
        val n = sql.length
        while (i < n) {
            val c = sql[i]
            val next = if (i + 1 < n) sql[i + 1] else '\u0000'
            when {
                // Single-line comment: -- ... \n
                c == '-' && next == '-' -> {
                    out.append(' ')
                    i += 2
                    while (i < n && sql[i] != '\n') i++
                }
                // Block comment: /* ... */
                c == '/' && next == '*' -> {
                    out.append(' ')
                    i += 2
                    while (i + 1 < n && !(sql[i] == '*' && sql[i + 1] == '/')) i++
                    i = if (i + 1 < n) i + 2 else n
                }
                // Single-quoted SQL string literal (handles escaped '' inside)
                c == '\'' -> {
                    out.append("''")
                    i++
                    while (i < n) {
                        if (sql[i] == '\'') {
                            if (i + 1 < n && sql[i + 1] == '\'') {
                                i += 2
                                continue
                            }
                            i++
                            break
                        }
                        i++
                    }
                }
                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return out.toString()
    }

    /**
     * Converts a [SqlQueryResult] into a JSON object for Gemini `functionResponse`,
     * enforcing [MAX_JSON_RESULT_CHARS] by gracefully truncating trailing rows if needed.
     */
    fun toToolResponseJson(
        result: SqlQueryResult,
        maxChars: Int = MAX_JSON_RESULT_CHARS
    ): JsonObject {
        val limitedRows = mutableListOf<kotlinx.serialization.json.JsonArray>()
        var truncated = result.truncated

        // Conservative overhead allowance for metadata keys + columns array.
        val columnsJson = buildJsonArray {
            result.columns.forEach { add(JsonPrimitive(it)) }
        }
        var approxChars = 120 + columnsJson.toString().length

        for (row in result.rows) {
            val rowJson = buildJsonArray {
                row.forEach { cell ->
                    when (cell) {
                        SqlCell.NullValue -> add(JsonNull)
                        is SqlCell.IntValue -> add(JsonPrimitive(cell.value))
                        is SqlCell.RealValue -> add(JsonPrimitive(roundForJson(cell.value)))
                        is SqlCell.TextValue -> add(JsonPrimitive(cell.value))
                    }
                }
            }
            val rowLen = rowJson.toString().length + 2
            if (limitedRows.isNotEmpty() && approxChars + rowLen > maxChars) {
                truncated = true
                break
            }
            approxChars += rowLen
            limitedRows += rowJson
        }

        return buildJsonObject {
            put("columns", columnsJson)
            put("rows", kotlinx.serialization.json.JsonArray(limitedRows))
            put("row_count", limitedRows.size)
            put("total_row_count", result.totalRowCount)
            put("truncated", truncated)
            if (truncated) {
                put(
                    "hint",
                    "Results were truncated. Refine your query with GROUP BY, a narrower date filter, or LIMIT."
                )
            }
        }
    }

    private fun roundForJson(value: Double): Double {
        if (!value.isFinite()) return 0.0
        val rounded = kotlin.math.round(value * 100.0) / 100.0
        return rounded
    }
}
