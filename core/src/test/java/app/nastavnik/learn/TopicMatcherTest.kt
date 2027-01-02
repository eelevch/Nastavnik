package app.nastavnik.learn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TopicMatcherTest {
    @Test
    fun matchesRealisticMentorTopics() {
        val cases = listOf(
            "@@ тема Экстремумы функции" to "extrema_optimization",
            "Решение квадратного уравнения" to "quadratic_equations",
            "Линейное уравнение с одной переменной" to "linear_equations",
            "Свойства логарифмов" to "logarithms",
            "Теорема Пифагора в прямоугольном треугольнике" to "pythagoras",
            "Производная многочлена" to "derivatives",
            "Арифметическая прогрессия, сумма членов" to "arithmetic_progression",
            "Система линейных уравнений методом сложения" to "linear_systems",
            "Площадь треугольника по основанию и высоте" to "triangle_area",
            "Обыкновенные дроби: сложение и вычитание" to "fractions",
            "Задачи на проценты и скидки" to "percents",
            "Угловой коэффициент линейной функции" to "linear_function",
            "Свойства степеней с целым показателем" to "powers",
            "Предел функции при x стремящемся к нулю" to "limits",
            "Определитель матрицы 3 на 3" to "matrices_determinants",
            "Определённый интеграл, формула Ньютона-Лейбница" to "integrals",
            "Тригонометрические уравнения с синусом" to "trig_equations",
        )
        for ((input, expectedId) in cases) {
            val matched = TopicMatcher.match(input)
            assertEquals("Input '$input'", expectedId, matched?.id)
        }
    }

    @Test
    fun returnsNullForUnrelatedText() {
        assertNull(TopicMatcher.match(""))
        assertNull(TopicMatcher.match("Привет, как дела"))
        assertNull(TopicMatcher.match("История Древнего Рима"))
    }
}
