package app.nastavnik.math

import app.nastavnik.math.generators.ArithmeticProgressionGenerator
import app.nastavnik.math.generators.DerivativePolyGenerator
import app.nastavnik.math.generators.FractionsGenerator
import app.nastavnik.math.generators.LinearEquationGenerator
import app.nastavnik.math.generators.LinearFunctionGenerator
import app.nastavnik.math.generators.LinearSystemGenerator
import app.nastavnik.math.generators.LogBasicGenerator
import app.nastavnik.math.generators.PercentGenerator
import app.nastavnik.math.generators.PowersGenerator
import app.nastavnik.math.generators.PythagorasGenerator
import app.nastavnik.math.generators.QuadraticEquationGenerator
import app.nastavnik.math.generators.TriangleAreaGenerator

/**
 * Реестр детерминированных генераторов задач и кодов вариантов.
 * Код задачи имеет вид `<GENID-UPPER>-<level>-<seed base36>`, например `QUAD_EQ-2-1A3F`.
 */
object TaskBank {
    val all: List<TaskGenerator> = listOf(
        LinearEquationGenerator(),
        QuadraticEquationGenerator(),
        FractionsGenerator(),
        PercentGenerator(),
        PowersGenerator(),
        LinearSystemGenerator(),
        ArithmeticProgressionGenerator(),
        DerivativePolyGenerator(),
        PythagorasGenerator(),
        TriangleAreaGenerator(),
        LinearFunctionGenerator(),
        LogBasicGenerator(),
    )

    val byId: Map<String, TaskGenerator> = all.associateBy { it.id }

    fun forTopic(topicId: String): List<TaskGenerator> = all.filter { it.topicId == topicId }

    fun generate(genId: String, level: Int, seed: Long): GeneratedTask {
        val gen = byId[genId] ?: throw IllegalArgumentException("Неизвестный генератор: $genId")
        return gen.generate(seed, level.coerceIn(1, 3))
    }

    /** Короткий код задачи для отправки другу, репетитору или повторного открытия. */
    fun code(task: GeneratedTask): String = code(task.genId, task.level, task.seed)

    fun code(genId: String, level: Int, seed: Long): String {
        val seedStr = java.lang.Long.toUnsignedString(seed, 36).uppercase()
        return "${genId.uppercase()}-${level.coerceIn(1, 3)}-$seedStr"
    }

    /** Восстанавливает задачу по коду (регистр не важен). Возвращает null при неверном формате. */
    fun fromCode(rawCode: String): GeneratedTask? {
        val trimmed = rawCode.trim()
        val parts = trimmed.split('-')
        if (parts.size != 3) return null
        val genId = parts[0].lowercase()
        val level = parts[1].toIntOrNull() ?: return null
        if (level !in 1..3) return null
        val seed = try {
            java.lang.Long.parseUnsignedLong(parts[2].lowercase(), 36)
        } catch (_: NumberFormatException) {
            return null
        }
        val gen = byId[genId] ?: return null
        return gen.generate(seed, level)
    }
}
