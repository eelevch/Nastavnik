package app.nastavnik.math

import java.math.BigInteger

/**
 * Точное рациональное число p/q (q > 0, НОД(|p|, q) = 1).
 * Отображается с типографским минусом «−» и без лишнего знаменателя 1.
 */
class Q private constructor(val num: BigInteger, val den: BigInteger) : Comparable<Q> {

    val isInteger: Boolean get() = den == BigInteger.ONE
    val isZero: Boolean get() = num == BigInteger.ZERO
    val sign: Int get() = num.signum()

    operator fun unaryMinus(): Q = Q(num.negate(), den)
    operator fun unaryPlus(): Q = this

    operator fun plus(other: Q): Q = of(num * other.den + other.num * den, den * other.den)
    operator fun minus(other: Q): Q = of(num * other.den - other.num * den, den * other.den)
    operator fun times(other: Q): Q = of(num * other.num, den * other.den)
    operator fun div(other: Q): Q {
        require(!other.isZero) { "Деление на ноль" }
        return of(num * other.den, den * other.num)
    }

    fun abs(): Q = if (num.signum() < 0) -this else this

    fun pow(exp: Int): Q {
        val e = exp.toLong()
        require(kotlin.math.abs(e) <= 10_000L) { "Слишком большая степень: $exp" }
        return when {
            exp == 0 -> ONE
            exp > 0 -> Q(num.pow(exp), den.pow(exp))
            else -> {
                require(!isZero) { "Ноль в отрицательной степени" }
                val pos = (-e).toInt()
                of(den.pow(pos), num.pow(pos))
            }
        }
    }

    fun toDouble(): Double = num.toDouble() / den.toDouble()

    fun toLongExact(): Long? = if (isInteger && num >= BigInteger.valueOf(Long.MIN_VALUE) && num <= BigInteger.valueOf(Long.MAX_VALUE)) {
        num.toLong()
    } else {
        null
    }

    /** Красивое представление с типографским минусом «−». */
    fun display(): String {
        val neg = num.signum() < 0
        val absNum = num.abs()
        val body = if (isInteger) absNum.toString() else "$absNum/$den"
        return if (neg) "$MINUS$body" else body
    }

    /** Десятичная запись, если дробь конечная десятичная (знаменатель 2^a·5^b), иначе обыкновенная. */
    fun displayDecimalIfFinite(): String {
        if (isInteger) return display()
        var d = den
        var twos = 0
        var fives = 0
        while (d.mod(TWO_BI) == BigInteger.ZERO) {
            d = d.divide(TWO_BI)
            twos++
        }
        while (d.mod(FIVE_BI) == BigInteger.ZERO) {
            d = d.divide(FIVE_BI)
            fives++
        }
        if (d != BigInteger.ONE) return display()
        val scale = maxOf(twos, fives)
        val factor = TWO_BI.pow(scale - twos) * FIVE_BI.pow(scale - fives)
        val scaled = num.abs() * factor
        val pow10 = BigInteger.TEN.pow(scale)
        val intPart = scaled.divide(pow10)
        val fracPart = scaled.mod(pow10).toString().padStart(scale, '0').trimEnd('0')
        val signStr = if (num.signum() < 0) MINUS else ""
        return if (fracPart.isEmpty()) "$signStr$intPart" else "$signStr$intPart,$fracPart"
    }

    override fun compareTo(other: Q): Int = (num * other.den).compareTo(other.num * den)

    override fun equals(other: Any?): Boolean = other is Q && num == other.num && den == other.den

    override fun hashCode(): Int = 31 * num.hashCode() + den.hashCode()

    override fun toString(): String = display()

    companion object {
        const val MINUS = "−"
        private val TWO_BI = BigInteger.valueOf(2)
        private val FIVE_BI = BigInteger.valueOf(5)

        val ZERO = Q(BigInteger.ZERO, BigInteger.ONE)
        val ONE = Q(BigInteger.ONE, BigInteger.ONE)
        val HALF = Q(BigInteger.ONE, BigInteger.valueOf(2))

        fun of(n: Long, d: Long = 1L): Q = of(BigInteger.valueOf(n), BigInteger.valueOf(d))
        fun of(n: Int, d: Int = 1): Q = of(BigInteger.valueOf(n.toLong()), BigInteger.valueOf(d.toLong()))

        fun of(n: BigInteger, d: BigInteger = BigInteger.ONE): Q {
            require(d != BigInteger.ZERO) { "Знаменатель не может быть нулём" }
            if (n == BigInteger.ZERO) return ZERO
            val signD = d.signum()
            val nn = if (signD < 0) n.negate() else n
            val dd = if (signD < 0) d.negate() else d
            val g = nn.abs().gcd(dd)
            return Q(nn.divide(g), dd.divide(g))
        }

        private val MIXED_FRAC_RE = Regex("""^\s*([+-])?\s*(\d+)[\s\u00A0]+(\d+)\s*/\s*(\d+)\s*$""")
        private val SPACED_DIGITS_RE = Regex("""\d[\s\u00A0]+\d""")

        /**
         * Разбирает число: целое («-5», «−5»), обыкновенную дробь («3/4», «-6/8»),
         * смешанное число («1 1/2», «−2 3/4»), десятичную («0,75», «0.75», «-1,25»).
         * Возвращает null при неверном формате.
         */
        fun parse(raw: String): Q? {
            val norm = normalizeMinus(raw)
            MIXED_FRAC_RE.matchEntire(norm)?.let { m ->
                val neg = m.groupValues[1] == "-"
                val whole = m.groupValues[2].toBigIntegerOrNull() ?: return null
                val num = m.groupValues[3].toBigIntegerOrNull() ?: return null
                val den = m.groupValues[4].toBigIntegerOrNull() ?: return null
                if (den == BigInteger.ZERO) return null
                val total = whole * den + num
                return of(if (neg) total.negate() else total, den)
            }
            if (SPACED_DIGITS_RE.containsMatchIn(norm)) return null
            val s = norm.replace(" ", "").replace("\u00A0", "")
            if (s.isEmpty()) return null
            val slashIdx = s.indexOf('/')
            if (slashIdx >= 0) {
                if (s.indexOf('/', slashIdx + 1) >= 0) return null
                val left = parseDecimalOrInt(s.substring(0, slashIdx)) ?: return null
                val right = parseDecimalOrInt(s.substring(slashIdx + 1)) ?: return null
                if (right.isZero) return null
                return left / right
            }
            return parseDecimalOrInt(s)
        }

        internal fun normalizeMinus(s: String): String =
            s.replace('−', '-').replace('–', '-').replace('—', '-')

        private fun parseDecimalOrInt(s: String): Q? {
            if (s.isEmpty()) return null
            var idx = 0
            var negative = false
            when (s[0]) {
                '-' -> {
                    negative = true
                    idx = 1
                }
                '+' -> idx = 1
            }
            if (idx >= s.length) return null
            val body = s.substring(idx).replace(',', '.')
            val dotIdx = body.indexOf('.')
            if (dotIdx < 0) {
                if (!body.all { it.isDigit() }) return null
                val bi = body.toBigIntegerOrNull() ?: return null
                return of(if (negative) bi.negate() else bi, BigInteger.ONE)
            }
            if (body.indexOf('.', dotIdx + 1) >= 0) return null
            val intStr = body.substring(0, dotIdx)
            val fracStr = body.substring(dotIdx + 1)
            if (intStr.isEmpty() && fracStr.isEmpty()) return null
            if (!intStr.all { it.isDigit() } || !fracStr.all { it.isDigit() }) return null
            val digits = (intStr.ifEmpty { "0" }) + fracStr
            val num = digits.toBigIntegerOrNull() ?: return null
            val den = BigInteger.TEN.pow(fracStr.length)
            return of(if (negative) num.negate() else num, den)
        }
    }
}
