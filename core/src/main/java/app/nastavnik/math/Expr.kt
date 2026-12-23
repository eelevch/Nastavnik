package app.nastavnik.math

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Ошибка разбора математического выражения с понятным сообщением на русском. */
class ExprParseException(message: String) : IllegalArgumentException(message)

/** Узел абстрактного синтаксического дерева выражения. */
sealed interface Expr {
    data class Num(val raw: String, val exact: Q?, val doubleValue: Double) : Expr
    data class Var(val name: String) : Expr
    data object Pi : Expr
    data class Unary(val op: Char, val arg: Expr) : Expr
    data class Binary(val op: Char, val left: Expr, val right: Expr) : Expr
    data class Call(val fn: String, val arg: Expr) : Expr

    fun evalDouble(vars: Map<String, Double> = emptyMap()): Double = when (this) {
        is Num -> doubleValue
        is Var -> vars[name] ?: throw ExprParseException("Неизвестная переменная «$name»")
        Pi -> Math.PI
        is Unary -> when (op) {
            '-' -> -arg.evalDouble(vars)
            '+' -> arg.evalDouble(vars)
            else -> error("Неизвестный унарный оператор $op")
        }
        is Binary -> {
            val l = left.evalDouble(vars)
            val r = right.evalDouble(vars)
            when (op) {
                '+' -> l + r
                '-' -> l - r
                '*' -> l * r
                '/' -> l / r
                '^' -> l.pow(r)
                else -> error("Неизвестный оператор $op")
            }
        }
        is Call -> {
            val v = arg.evalDouble(vars)
            when (fn) {
                "sqrt" -> sqrt(v)
                "sin" -> sin(v)
                "cos" -> cos(v)
                "ln" -> ln(v)
                "log" -> log10(v)
                "abs" -> abs(v)
                else -> throw ExprParseException("Неизвестная функция «$fn»")
            }
        }
    }

    /** Точное вычисление в рациональных числах Q, если возможно (иначе null). */
    fun evalExact(vars: Map<String, Q> = emptyMap()): Q? {
        return when (this) {
            is Num -> exact
            is Var -> vars[name]
            Pi -> null
            is Unary -> {
                val v = arg.evalExact(vars) ?: return null
                if (op == '-') -v else v
            }
            is Binary -> {
                val l = left.evalExact(vars) ?: return null
                val r = right.evalExact(vars) ?: return null
                when (op) {
                    '+' -> l + r
                    '-' -> l - r
                    '*' -> l * r
                    '/' -> if (r.isZero) null else l / r
                    '^' -> {
                        val exp = r.toLongExact() ?: return null
                        if (abs(exp) > 100) return null
                        if (l.isZero && exp < 0) return null
                        l.pow(exp.toInt())
                    }
                    else -> null
                }
            }
            is Call -> {
                if (fn == "abs") {
                    arg.evalExact(vars)?.abs()
                } else if (fn == "sqrt") {
                    val v = arg.evalExact(vars) ?: return null
                    if (v.sign < 0) return null
                    val rn = exactIntSqrt(v.num) ?: return null
                    val rd = exactIntSqrt(v.den) ?: return null
                    Q.of(rn, rd)
                } else {
                    null
                }
            }
        }
    }

    companion object {
        fun parse(input: String): Expr {
            val tokens = tokenize(input)
            if (tokens.isEmpty()) throw ExprParseException("Пустое выражение")
            val parser = Parser(tokens)
            val expr = parser.parseExpression()
            if (!parser.isAtEnd()) {
                throw ExprParseException("Лишний символ «${parser.peek().raw}» в выражении")
            }
            return expr
        }

        private fun exactIntSqrt(n: java.math.BigInteger): java.math.BigInteger? {
            if (n.signum() < 0) return null
            if (n == java.math.BigInteger.ZERO || n == java.math.BigInteger.ONE) return n
            var x = n.shiftRight(n.bitLength() / 2)
            while (true) {
                val y = (x + n.divide(x)).shiftRight(1)
                if (y >= x) break
                x = y
            }
            return if (x * x == n) x else null
        }

        private enum class TokKind { NUM, IDENT, OP, LPAREN, RPAREN, SQRT, SUP }
        private data class Token(val kind: TokKind, val raw: String)

        private val FUNCTIONS = setOf("sqrt", "sin", "cos", "ln", "log", "abs")

        private fun superscriptDigit(c: Char): Char? = when (c) {
            '⁰' -> '0'
            '¹' -> '1'
            '²' -> '2'
            '³' -> '3'
            '⁴' -> '4'
            '⁵' -> '5'
            '⁶' -> '6'
            '⁷' -> '7'
            '⁸' -> '8'
            '⁹' -> '9'
            else -> null
        }

        private fun tokenize(input: String): List<Token> {
            val s = Q.normalizeMinus(input)
            val out = ArrayList<Token>()
            var i = 0
            while (i < s.length) {
                val c = s[i]
                when {
                    c.isWhitespace() -> i++
                    c.isDigit() || ((c == '.' || c == ',') && i + 1 < s.length && s[i + 1].isDigit()) -> {
                        val start = i
                        var seenSep = false
                        while (i < s.length) {
                            val ch = s[i]
                            if (ch.isDigit()) {
                                i++
                            } else if ((ch == '.' || ch == ',') && !seenSep) {
                                seenSep = true
                                i++
                            } else {
                                break
                            }
                        }
                        val raw = s.substring(start, i)
                        if (raw == "." || raw == ",") {
                            throw ExprParseException("Ожидалось число рядом с «$raw»")
                        }
                        out += Token(TokKind.NUM, raw)
                    }
                    c == 'π' -> {
                        out += Token(TokKind.IDENT, "pi")
                        i++
                    }
                    c == '√' -> {
                        out += Token(TokKind.SQRT, "√")
                        i++
                    }
                    superscriptDigit(c) != null -> {
                        val sb = StringBuilder()
                        while (i < s.length) {
                            val d = superscriptDigit(s[i]) ?: break
                            sb.append(d)
                            i++
                        }
                        out += Token(TokKind.SUP, sb.toString())
                    }
                    c == '+' || c == '-' || c == '^' -> {
                        out += Token(TokKind.OP, c.toString())
                        i++
                    }
                    c == '*' || c == '·' || c == '×' -> {
                        out += Token(TokKind.OP, "*")
                        i++
                    }
                    c == '/' || c == ':' || c == '÷' -> {
                        out += Token(TokKind.OP, "/")
                        i++
                    }
                    c == '(' -> {
                        out += Token(TokKind.LPAREN, "(")
                        i++
                    }
                    c == ')' -> {
                        out += Token(TokKind.RPAREN, ")")
                        i++
                    }
                    c.isLetter() -> {
                        val start = i
                        while (i < s.length && s[i].isLetter()) i++
                        val word = s.substring(start, i).lowercase()
                        if (word in FUNCTIONS || word == "pi") {
                            out += Token(TokKind.IDENT, word)
                        } else {
                            // Несколько букв подряд (например, xy) — как произведение переменных;
                            // кириллические двойники (х, у, а, с, е, р) приводим к латинице.
                            for (ch in word) {
                                val latin = when (ch) {
                                    'х' -> 'x'
                                    'у' -> 'y'
                                    'а' -> 'a'
                                    'с' -> 'c'
                                    'е' -> 'e'
                                    'р' -> 'p'
                                    else -> ch
                                }
                                out += Token(TokKind.IDENT, latin.toString())
                            }
                        }
                    }
                    else -> throw ExprParseException("Непонятный символ «$c»")
                }
            }
            return out
        }

        private class Parser(private val tokens: List<Token>) {
            private var pos = 0

            fun isAtEnd(): Boolean = pos >= tokens.size
            fun peek(): Token = tokens[pos]
            private fun advance(): Token = tokens[pos++]

            fun parseExpression(): Expr = parseAddSub()

            private fun parseAddSub(): Expr {
                var left = parseMulDiv()
                while (!isAtEnd() && peek().kind == TokKind.OP && (peek().raw == "+" || peek().raw == "-")) {
                    val op = advance().raw[0]
                    val right = parseMulDiv()
                    left = Binary(op, left, right)
                }
                return left
            }

            private fun parseMulDiv(): Expr {
                var left = parseUnary()
                while (!isAtEnd()) {
                    val next = peek()
                    if (next.kind == TokKind.OP && (next.raw == "*" || next.raw == "/")) {
                        val op = advance().raw[0]
                        val right = parseUnary()
                        left = Binary(op, left, right)
                    } else if (startsImplicitMul(next)) {
                        val right = parsePower()
                        left = Binary('*', left, right)
                    } else {
                        break
                    }
                }
                return left
            }

            private fun startsImplicitMul(t: Token): Boolean =
                t.kind == TokKind.LPAREN || t.kind == TokKind.IDENT || t.kind == TokKind.SQRT

            private fun parseUnary(): Expr {
                if (!isAtEnd() && peek().kind == TokKind.OP && (peek().raw == "-" || peek().raw == "+")) {
                    val op = advance().raw[0]
                    return Unary(op, parseUnary())
                }
                return parsePower()
            }

            private fun parsePower(): Expr {
                var base = parsePostfix()
                if (!isAtEnd() && peek().kind == TokKind.OP && peek().raw == "^") {
                    advance()
                    val exp = parseUnary()
                    base = Binary('^', base, exp)
                }
                return base
            }

            private fun parsePostfix(): Expr {
                var node = parsePrimary()
                while (!isAtEnd() && peek().kind == TokKind.SUP) {
                    val sup = advance().raw
                    val exp = Num(sup, Q.parse(sup), sup.toDouble())
                    node = Binary('^', node, exp)
                }
                return node
            }

            private fun parsePrimary(): Expr {
                if (isAtEnd()) throw ExprParseException("Выражение оборвалось слишком рано")
                val tok = advance()
                return when (tok.kind) {
                    TokKind.NUM -> {
                        val exact = Q.parse(tok.raw)
                        val dbl = tok.raw.replace(',', '.').toDoubleOrNull()
                            ?: throw ExprParseException("Не удалось прочитать число «${tok.raw}»")
                        Num(tok.raw, exact, dbl)
                    }
                    TokKind.SQRT -> {
                        val arg = if (!isAtEnd() && peek().kind == TokKind.LPAREN) {
                            advance()
                            val inner = parseExpression()
                            expectRparen()
                            inner
                        } else {
                            parsePower()
                        }
                        Call("sqrt", arg)
                    }
                    TokKind.IDENT -> {
                        when {
                            tok.raw == "pi" -> Pi
                            tok.raw in FUNCTIONS -> {
                                val arg = if (!isAtEnd() && peek().kind == TokKind.LPAREN) {
                                    advance()
                                    val inner = parseExpression()
                                    expectRparen()
                                    inner
                                } else {
                                    parseUnary()
                                }
                                Call(tok.raw, arg)
                            }
                            else -> Var(tok.raw)
                        }
                    }
                    TokKind.LPAREN -> {
                        val inner = parseExpression()
                        expectRparen()
                        inner
                    }
                    TokKind.RPAREN -> throw ExprParseException("Лишняя закрывающая скобка «)»")
                    TokKind.OP -> throw ExprParseException("Неожиданный знак «${tok.raw}»")
                    TokKind.SUP -> throw ExprParseException("Степень «${tok.raw}» без основания")
                }
            }

            private fun expectRparen() {
                if (isAtEnd() || peek().kind != TokKind.RPAREN) {
                    throw ExprParseException("Не закрыта скобка «(»")
                }
                advance()
            }
        }
    }
}
