package app.nastavnik.math.generators

import app.nastavnik.math.Q

/** Форматирование чисел и многочленов в чистый Unicode без LaTeX. */
internal object MathFmt {
    const val MINUS = "−"
    const val MUL = "·"

    fun num(n: Int): String = if (n < 0) "$MINUS${-n}" else n.toString()
    fun num(n: Long): String = if (n < 0) "$MINUS${-n}" else n.toString()

    /** Первый член вида a·x (или x, −x). */
    fun leadVar(coef: Int, v: String = "x"): String = when (coef) {
        1 -> v
        -1 -> "$MINUS$v"
        else -> "${num(coef)}$v"
    }

    /** Последующий член вида + b·x или − b·x (пустая строка при 0). */
    fun signedVar(coef: Int, v: String = "x"): String = when {
        coef == 0 -> ""
        coef == 1 -> " + $v"
        coef == -1 -> " $MINUS $v"
        coef > 0 -> " + $coef$v"
        else -> " $MINUS ${-coef}$v"
    }

    /** Последующий свободный член + c или − c (пустая строка при 0). */
    fun signedConst(c: Int): String = when {
        c == 0 -> ""
        c > 0 -> " + $c"
        else -> " $MINUS ${-c}"
    }

    /** Скобка (x + b) или (x − |b|). */
    fun parenXPlus(b: Int, v: String = "x"): String = when {
        b == 0 -> v
        b > 0 -> "($v + $b)"
        else -> "($v $MINUS ${-b})"
    }

    /** Верхний индекс для небольших целых степеней. */
    fun sup(exp: Int): String {
        val map = mapOf(
            '-' to '⁻', '0' to '⁰', '1' to '¹', '2' to '²', '3' to '³',
            '4' to '⁴', '5' to '⁵', '6' to '⁶', '7' to '⁷', '8' to '⁸', '9' to '⁹',
        )
        return exp.toString().map { map[it] ?: it }.joinToString("")
    }

    /** Нижний индекс для небольших положительных чисел. */
    fun sub(n: Int): String {
        val map = mapOf(
            '0' to '₀', '1' to '₁', '2' to '₂', '3' to '₃', '4' to '₄',
            '5' to '₅', '6' to '₆', '7' to '₇', '8' to '₈', '9' to '₉',
        )
        return n.toString().map { map[it] ?: it }.joinToString("")
    }

    /** Многочлен от старшей степени к младшей: pairs = (coef, power). */
    fun poly(terms: List<Pair<Int, Int>>, v: String = "x"): String {
        val sb = StringBuilder()
        for ((coef, deg) in terms) {
            if (coef == 0) continue
            val first = sb.isEmpty()
            val absC = kotlin.math.abs(coef)
            val sign = when {
                first && coef < 0 -> MINUS
                first -> ""
                coef < 0 -> " $MINUS "
                else -> " + "
            }
            val body = when (deg) {
                0 -> absC.toString()
                1 -> if (absC == 1) v else "$absC$v"
                else -> {
                    val p = "$v${sup(deg)}"
                    if (absC == 1) p else "$absC$p"
                }
            }
            sb.append(sign).append(body)
        }
        return if (sb.isEmpty()) "0" else sb.toString()
    }

    /** Форматирует дробь в скобках, если отрицательная (для операций вида a/b − (−c/d)). */
    fun fracParen(q: Q): String = if (q.sign < 0) "(${q.display()})" else q.display()
}
