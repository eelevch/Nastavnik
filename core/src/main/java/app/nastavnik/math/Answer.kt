package app.nastavnik.math

import kotlin.math.abs
import kotlin.random.Random

/** Эталонный ответ математической задачи. */
sealed interface Answer {
    data class Num(val value: Q) : Answer
    /** Неупорядоченное множество корней; пустой список — «нет корней». */
    data class NumSet(val values: List<Q>) : Answer
    /** Точка/пара (x; y), например решение системы уравнений. */
    data class Point(val x: Q, val y: Q) : Answer
    data class Approx(val value: Double, val tol: Double = 1e-2) : Answer
    data class ExprAns(val expr: String, val vars: List<String> = listOf("x")) : Answer

    /** Каноническая строка ответа для показа ученику и самопроверки. */
    fun canonicalText(): String = when (this) {
        is Num -> value.display()
        is NumSet -> if (values.isEmpty()) "нет корней" else values.distinct().sorted().joinToString("; ") { it.display() }
        is Point -> "(${x.display()}; ${y.display()})"
        is Approx -> if (!value.isFinite()) {
            value.toString()
        } else {
            val rounded = kotlin.math.round(value * 1000.0) / 1000.0
            if (abs(rounded) < 1e15 && rounded == rounded.toLong().toDouble()) {
                Q.of(rounded.toLong()).display()
            } else {
                Q.normalizeMinus(rounded.toString()).replace('-', '−').replace('.', ',')
            }
        }
        is ExprAns -> expr
    }
}

sealed interface Check {
    data object Correct : Check
    data object Wrong : Check
    data class Unparsed(val reason: String) : Check
}

/**
 * Детерминированная проверка ответов ученика.
 * Понимает «x = 5», «Ответ: −3/4», русскую десятичную запятую «0,5»,
 * разделитель «;» для корней и координат, а также «нет корней» / «∅».
 */
object AnswerChecker {
    private val LEADING_PREFIX = Regex("""^(?:ответ\s*[:=]\s*)""", RegexOption.IGNORE_CASE)
    private val VAR_ASSIGN = Regex("""^[a-zа-яё][0-9₀₁₂₃₄₅₆₇₈₉]*'?\s*(?:\(\s*[a-zа-яё]\s*\))?\s*=\s*""", RegexOption.IGNORE_CASE)
    private val NO_ROOTS_TOKENS = setOf("нет", "нет корней", "нет решений", "корней нет", "решений нет", "∅", "ø", "пусто")

    fun check(expected: Answer, rawInput: String): Check {
        val cleaned = stripPrefix(rawInput)
        if (cleaned.isEmpty()) return Check.Unparsed("Введите ответ")

        return when (expected) {
            is Answer.Num -> checkNum(expected, cleaned)
            is Answer.NumSet -> checkNumSet(expected, cleaned)
            is Answer.Point -> checkPoint(expected, cleaned)
            is Answer.Approx -> checkApprox(expected, cleaned)
            is Answer.ExprAns -> checkExpr(expected, cleaned)
        }
    }

    private fun stripPrefix(raw: String): String {
        var s = raw.trim()
        while (LEADING_PREFIX.containsMatchIn(s)) {
            s = LEADING_PREFIX.replaceFirst(s, "").trim()
        }
        return s.trimEnd('.')
    }

    private fun parseExactValue(raw: String): Pair<Q?, String?> {
        val s = VAR_ASSIGN.replaceFirst(raw.trim(), "").trim()
        if (s.isEmpty()) return null to "Пустое значение"
        Q.parse(s)?.let { return it to null }
        return try {
            val expr = Expr.parse(s)
            val exact = expr.evalExact()
            if (exact != null) exact to null
            else null to "Ожидалось числовое значение"
        } catch (e: ExprParseException) {
            null to (e.message ?: "Не удалось разобрать число")
        }
    }

    private fun checkNum(expected: Answer.Num, cleaned: String): Check {
        val (parsed, err) = parseExactValue(cleaned)
        if (parsed == null) return Check.Unparsed(err ?: "Не удалось разобрать число")
        return if (parsed == expected.value) Check.Correct else Check.Wrong
    }

    private fun checkNumSet(expected: Answer.NumSet, cleaned: String): Check {
        val lower = cleaned.lowercase().replace(Regex("""\s+"""), " ")
        if (lower in NO_ROOTS_TOKENS) {
            return if (expected.values.isEmpty()) Check.Correct else Check.Wrong
        }
        val parts = splitMultiValues(cleaned)
        val parsed = ArrayList<Q>(parts.size)
        for (part in parts) {
            val (q, err) = parseExactValue(part)
            if (q == null) return Check.Unparsed(err ?: "Не удалось разобрать корень «$part». Разделяйте корни точкой с запятой «;»")
            parsed += q
        }
        val expectedSet = expected.values.toSet()
        val actualSet = parsed.toSet()
        return if (expectedSet == actualSet) Check.Correct else Check.Wrong
    }

    private fun checkPoint(expected: Answer.Point, cleaned: String): Check {
        var body = cleaned.trim()
        if (body.startsWith("(") && body.endsWith(")")) {
            body = body.substring(1, body.length - 1).trim()
        }
        val parts = splitPointParts(body)
        if (parts.size != 2) {
            return Check.Unparsed("Запишите пару чисел через «;», например: (2; −3) или x=2; y=−3")
        }
        var xVal: Q? = null
        var yVal: Q? = null
        var positional = true
        for (part in parts) {
            val trimmed = part.trim()
            val eqIdx = trimmed.indexOf('=')
            if (eqIdx > 0) {
                val name = trimmed.substring(0, eqIdx).trim().lowercase()
                val rhs = trimmed.substring(eqIdx + 1).trim()
                val (q, err) = parseExactValue(rhs)
                if (q == null) return Check.Unparsed(err ?: "Не удалось разобрать координату «$trimmed»")
                when (name) {
                    "x", "х" -> { xVal = q; positional = false }
                    "y", "у" -> { yVal = q; positional = false }
                    else -> return Check.Unparsed("Неизвестная координата «$name»")
                }
            }
        }
        val actualX: Q
        val actualY: Q
        if (!positional && xVal != null && yVal != null) {
            actualX = xVal
            actualY = yVal
        } else if (positional) {
            val (qx, errX) = parseExactValue(parts[0])
            if (qx == null) return Check.Unparsed(errX ?: "Не удалось разобрать первую координату")
            val (qy, errY) = parseExactValue(parts[1])
            if (qy == null) return Check.Unparsed(errY ?: "Не удалось разобрать вторую координату")
            actualX = qx
            actualY = qy
        } else {
            return Check.Unparsed("Укажите обе координаты x и y")
        }
        return if (actualX == expected.x && actualY == expected.y) Check.Correct else Check.Wrong
    }

    private fun checkApprox(expected: Answer.Approx, cleaned: String): Check {
        val s = VAR_ASSIGN.replaceFirst(cleaned, "").trim()
        val actual = try {
            Expr.parse(s).evalDouble()
        } catch (e: ExprParseException) {
            return Check.Unparsed(e.message ?: "Не удалось разобрать число")
        }
        if (!actual.isFinite()) return Check.Unparsed("Значение не определено")
        return if (abs(actual - expected.value) <= expected.tol) Check.Correct else Check.Wrong
    }

    private fun checkExpr(expected: Answer.ExprAns, cleaned: String): Check {
        val s = VAR_ASSIGN.replaceFirst(cleaned, "").trim()
        val expectedAst = try {
            Expr.parse(expected.expr)
        } catch (e: ExprParseException) {
            return Check.Unparsed("Ошибка эталонного выражения")
        }
        val actualAst = try {
            Expr.parse(s)
        } catch (e: ExprParseException) {
            return Check.Unparsed(e.message ?: "Не удалось разобрать выражение")
        }
        val rng = Random(42_1337L)
        var validChecks = 0
        val ranges = listOf(-6.0 to 6.0, 0.1 to 20.0)
        for ((lo, hi) in ranges) {
            if (validChecks >= 7) break
            for (attempt in 0 until 32) {
                val env = HashMap<String, Double>(expected.vars.size)
                for (v in expected.vars) {
                    env[v] = rng.nextDouble(lo, hi)
                }
                val ev = try { expectedAst.evalDouble(env) } catch (_: Exception) { continue }
                val av = try { actualAst.evalDouble(env) } catch (_: Exception) { continue }
                if (!ev.isFinite() || !av.isFinite()) continue
                validChecks++
                val tol = 1e-5 * maxOf(1.0, abs(ev))
                if (abs(av - ev) > tol) return Check.Wrong
                if (validChecks >= 7) break
            }
        }
        if (validChecks < 5) return Check.Unparsed("Не удалось сравнить выражение в области определения")
        return Check.Correct
    }

    /**
     * Разделяет несколько значений для множества корней:
     * всегда по «;», а также по запятой с пробелом («2, 5» или «x1=2, x2=5»),
     * но НЕ трогает русскую десятичную запятую («2,5» остаётся одним числом).
     */
    private fun splitMultiValues(s: String): List<String> {
        if (s.contains(';')) {
            return s.split(';').map { it.trim() }.filter { it.isNotEmpty() }
        }
        if (s.contains(", ") || Regex("""\s+и\s+""", RegexOption.IGNORE_CASE).containsMatchIn(s)) {
            return s.split(Regex(""",\s+|\s+и\s+""", RegexOption.IGNORE_CASE))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
        }
        return listOf(s.trim())
    }

    private fun splitPointParts(s: String): List<String> {
        if (s.contains(';')) {
            return s.split(';').map { it.trim() }.filter { it.isNotEmpty() }
        }
        if (s.contains(", ")) {
            return s.split(Regex(""",\s+""")).map { it.trim() }.filter { it.isNotEmpty() }
        }
        // Если есть оба присваивания x=... y=... без разделителя
        val xy = Regex("""[xyху]\s*=\s*[^,\s;]+""", RegexOption.IGNORE_CASE).findAll(s).map { it.value }.toList()
        if (xy.size == 2) return xy
        return listOf(s)
    }
}
