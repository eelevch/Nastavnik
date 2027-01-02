package app.nastavnik.math

/** Ошибочный ответ, который получается при конкретном типичном заблуждении. */
data class MisconceptionAnswer(
    val id: String,
    val answer: Answer,
)

/** Детерминированно сгенерированная задача с пошаговым разбором и диагностикой ошибок. */
data class GeneratedTask(
    val genId: String,
    val topicId: String,
    val level: Int,
    val seed: Long,
    /** Условие обычным Unicode-текстом без LaTeX. */
    val statement: String,
    val answer: Answer,
    val inputHint: String,
    val steps: List<String>,
    val misconceptions: List<MisconceptionAnswer>,
    val figure: Figure? = null,
)

/**
 * Точка расширения для математических генераторов (в том числе будущих личных генераторов владельца).
 * Реализация обязана быть чистой и детерминированной: одинаковые (seed, level) дают одинаковую задачу.
 */
interface TaskGenerator {
    val id: String
    val topicId: String
    val title: String
    fun generate(seed: Long, level: Int): GeneratedTask
}

/** Итог проверки и диагностики ответа ученика на сгенерированную задачу. */
sealed interface Diagnosis {
    data object Correct : Diagnosis
    data class MatchedMisconception(val misconception: Misconception) : Diagnosis
    data object Wrong : Diagnosis
    data class Unparsed(val reason: String) : Diagnosis
}

object TaskDiagnoser {
    fun evaluate(task: GeneratedTask, rawInput: String): Diagnosis {
        when (val main = AnswerChecker.check(task.answer, rawInput)) {
            Check.Correct -> return Diagnosis.Correct
            is Check.Unparsed -> return Diagnosis.Unparsed(main.reason)
            Check.Wrong -> Unit
        }
        for (mc in task.misconceptions) {
            if (AnswerChecker.check(mc.answer, rawInput) == Check.Correct) {
                val info = Misconceptions.get(mc.id)
                if (info != null) return Diagnosis.MatchedMisconception(info)
            }
        }
        return Diagnosis.Wrong
    }
}
