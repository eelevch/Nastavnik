package app.nastavnik.program

import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap

/**
 * Все предметы российской школьной программы (1–11 классы + вуз/самообразование).
 */
enum class SchoolSubject(
    val id: String,
    val title: String,
    val shortTitle: String,
    val grades: IntRange,
) {
    MATH("math", "Математика", "Матем.", 1..6),
    ALGEBRA("algebra", "Алгебра", "Алгебра", 7..11),
    GEOMETRY("geometry", "Геометрия", "Геом.", 7..11),
    PROBABILITY("probability", "Вероятность и статистика", "Вер. и стат.", 7..11),
    INFORMATICS("informatics", "Информатика", "Информ.", 1..11),
    RUSSIAN("russian", "Русский язык", "Русский", 1..11),
    LIT_READING("lit_reading", "Литературное чтение", "Чтение", 1..4),
    LITERATURE("literature", "Литература", "Литер.", 5..11),
    NATIVE_LANG("native_lang", "Родной язык", "Родн. яз.", 1..11),
    NATIVE_LIT("native_lit", "Родная литература", "Родн. лит.", 1..11),
    ENGLISH("english", "Иностранный язык", "Ин. яз.", 2..11),
    WORLD("world", "Окружающий мир", "Окр. мир", 1..4),
    ORKSE("orkse", "ОРКСЭ", "ОРКСЭ", 4..4),
    ODNKNR("odnknr", "ОДНКНР", "ОДНКНР", 5..6),
    HISTORY("history", "История", "История", 5..11),
    SOCIAL("social", "Обществознание", "Обществ.", 6..11),
    GEOGRAPHY("geography", "География", "Геогр.", 5..11),
    BIOLOGY("biology", "Биология", "Биология", 5..11),
    PHYSICS("physics", "Физика", "Физика", 7..11),
    CHEMISTRY("chemistry", "Химия", "Химия", 8..11),
    ASTRONOMY("astronomy", "Астрономия", "Астрон.", 10..11),
    ART("art", "ИЗО", "ИЗО", 1..8),
    MUSIC("music", "Музыка", "Музыка", 1..8),
    TECH("tech", "Труд (технология)", "Труд", 1..9),
    PE("pe", "Физкультура", "Физ-ра", 1..11),
    OBZR("obzr", "ОБЗР", "ОБЗР", 8..11),
    OTHER("other", "Другие предметы", "Другое", 1..11),
    ;

    val isMathTrack: Boolean
        get() = this == MATH || this == ALGEBRA || this == GEOMETRY || this == PROBABILITY

    companion object {
        fun byId(id: String?): SchoolSubject? = entries.firstOrNull { it.id == id }

        fun forGrade(grade: Int): List<SchoolSubject> = when (grade) {
            in 1..11 -> entries.filter { grade in it.grades }
            else -> listOf(
                ALGEBRA, GEOMETRY, PROBABILITY, PHYSICS, INFORMATICS,
                CHEMISTRY, BIOLOGY, RUSSIAN, LITERATURE, ENGLISH, HISTORY, SOCIAL, GEOGRAPHY, ASTRONOMY, OTHER,
            )
        }

        /** Стартовый набор предметов на «Книжной полке» для выбранного класса. */
        fun defaultShelf(grade: Int): List<SchoolSubject> = when (grade) {
            1 -> listOf(MATH, RUSSIAN, LIT_READING, WORLD)
            in 2..4 -> listOf(MATH, RUSSIAN, LIT_READING, ENGLISH, WORLD)
            5 -> listOf(MATH, RUSSIAN, LITERATURE, ENGLISH, HISTORY, BIOLOGY, GEOGRAPHY)
            6 -> listOf(MATH, RUSSIAN, LITERATURE, ENGLISH, HISTORY, BIOLOGY, GEOGRAPHY, SOCIAL)
            7 -> listOf(ALGEBRA, GEOMETRY, PHYSICS, RUSSIAN, ENGLISH, HISTORY, BIOLOGY, INFORMATICS)
            in 8..9 -> listOf(ALGEBRA, GEOMETRY, PHYSICS, CHEMISTRY, RUSSIAN, ENGLISH, HISTORY, INFORMATICS)
            in 10..11 -> listOf(ALGEBRA, GEOMETRY, PHYSICS, CHEMISTRY, RUSSIAN, ENGLISH, HISTORY, SOCIAL, INFORMATICS)
            else -> listOf(ALGEBRA, GEOMETRY, PHYSICS, INFORMATICS, ENGLISH, RUSSIAN)
        }
    }
}

/** Глава или раздел учебника с опциональной привязкой к узлам математического графа [Curriculum]. */
data class CatalogChapter(
    val number: String,
    val title: String,
    val topicIds: List<String> = emptyList(),
)

/**
 * Библиографическая карточка учебника из открытого Федерального перечня учебников (ФПУ Минпросвещения РФ).
 * Не содержит охраняемых авторским правом текстов страниц или сканов — только метаданные и оглавление.
 */
data class CatalogTextbook(
    val id: String,
    val subject: SchoolSubject,
    val gradeFrom: Int,
    val gradeTo: Int,
    val title: String,
    val authors: String,
    val publisher: String = "Просвещение",
    val chapters: List<CatalogChapter> = emptyList(),
    val fpuNumber: String = "",
    val inCurrentFpu: Boolean = true,
    val adaptive: Boolean = false,
    val level: String = "",
    val language: String = "",
    val parts: Int = 1,
    val coverUrl: String = "",
) {
    fun matchesGrade(grade: Int): Boolean = when (grade) {
        in 1..11 -> grade in gradeFrom..gradeTo
        else -> gradeTo >= 10
    }

    val gradeLabel: String
        get() = if (gradeFrom == gradeTo) "$gradeFrom кл." else "$gradeFrom–$gradeTo кл."

    val firstAuthorSurname: String
        get() = ProgramCatalog.extractAuthorSurname(authors)
}

object ProgramCatalog {

    private fun ch(num: String, title: String, vararg topics: String) =
        CatalogChapter(number = num, title = title, topicIds = topics.toList())

    /** 44 кураторских учебника с ручной разметкой глав и связкой с графом [Curriculum]. */
    private val curated: List<CatalogTextbook> = listOf(
        // ==================== МАТЕМАТИКА 5–6 ====================
        CatalogTextbook(
            id = "math5_vilenkin",
            subject = SchoolSubject.MATH,
            gradeFrom = 5,
            gradeTo = 5,
            title = "Математика. 5 класс",
            authors = "Виленкин Н. Я., Жохов В. И., Чесноков А. С.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Гл. 1", "Натуральные числа и шкалы", "natural_numbers"),
                ch("Гл. 2", "Сложение и вычитание натуральных чисел", "natural_numbers"),
                ch("Гл. 3", "Умножение и деление натуральных чисел", "natural_numbers", "divisibility"),
                ch("Гл. 4", "Площади и объёмы", "triangle_area"),
                ch("Гл. 5", "Обыкновенные дроби", "fractions"),
                ch("Гл. 6", "Десятичные дроби", "decimals", "percents"),
            ),
        ),
        CatalogTextbook(
            id = "math5_merzlyak",
            subject = SchoolSubject.MATH,
            gradeFrom = 5,
            gradeTo = 5,
            title = "Математика. 5 класс",
            authors = "Мерзляк А. Г., Полонский В. Б., Якир М. С.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Гл. 1", "Натуральные числа", "natural_numbers"),
                ch("Гл. 2", "Сложение и вычитание натуральных чисел", "natural_numbers"),
                ch("Гл. 3", "Умножение и деление натуральных чисел", "natural_numbers", "divisibility"),
                ch("Гл. 4", "Обыкновенные дроби", "fractions"),
                ch("Гл. 5", "Десятичные дроби и проценты", "decimals", "percents"),
            ),
        ),
        CatalogTextbook(
            id = "math5_nikolsky",
            subject = SchoolSubject.MATH,
            gradeFrom = 5,
            gradeTo = 5,
            title = "Математика. 5 класс (Арифметика)",
            authors = "Никольский С. М., Потапов М. К., Решетников Н. Н.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Гл. 1", "Натуральные числа и нуль", "natural_numbers"),
                ch("Гл. 2", "Измерение величин", "natural_numbers"),
                ch("Гл. 3", "Делимость натуральных чисел", "divisibility"),
                ch("Гл. 4", "Обыкновенные дроби", "fractions"),
            ),
        ),
        CatalogTextbook(
            id = "math6_vilenkin",
            subject = SchoolSubject.MATH,
            gradeFrom = 6,
            gradeTo = 6,
            title = "Математика. 6 класс",
            authors = "Виленкин Н. Я., Жохов В. И., Чесноков А. С.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Гл. 1", "Делимость чисел. НОД и НОК", "divisibility"),
                ch("Гл. 2", "Сложение и вычитание дробей с разными знаменателями", "fractions"),
                ch("Гл. 3", "Умножение и деление обыкновенных дробей", "fractions"),
                ch("Гл. 4", "Отношения, пропорции и проценты", "ratios_proportions", "percents"),
                ch("Гл. 5", "Положительные и отрицательные числа", "negative_numbers"),
                ch("Гл. 6", "Решение уравнений и координаты на плоскости", "linear_equations", "coordinate_plane"),
            ),
        ),
        CatalogTextbook(
            id = "math6_merzlyak",
            subject = SchoolSubject.MATH,
            gradeFrom = 6,
            gradeTo = 6,
            title = "Математика. 6 класс",
            authors = "Мерзляк А. Г., Полонский В. Б., Якир М. С.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Гл. 1", "Делимость натуральных чисел", "divisibility"),
                ch("Гл. 2", "Обыкновенные дроби", "fractions"),
                ch("Гл. 3", "Отношения и пропорции. Проценты", "ratios_proportions", "percents"),
                ch("Гл. 4", "Рациональные числа и действия над ними", "negative_numbers", "linear_equations", "coordinate_plane"),
            ),
        ),

        // ==================== АЛГЕБРА 7–11 ====================
        CatalogTextbook(
            id = "alg7_makarychev",
            subject = SchoolSubject.ALGEBRA,
            gradeFrom = 7,
            gradeTo = 7,
            title = "Алгебра. 7 класс",
            authors = "Макарычев Ю. Н., Миндюк Н. Г. (под ред. Теляковского С. А.)",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Гл. 1", "Выражения, тождества, уравнения", "algebraic_expressions", "linear_equations"),
                ch("Гл. 2", "Функции. Линейная функция", "coordinate_plane", "linear_function"),
                ch("Гл. 3", "Степень с натуральным показателем", "powers"),
                ch("Гл. 4", "Многочлены", "polynomials", "factoring"),
                ch("Гл. 5", "Формулы сокращённого умножения", "polynomials", "factoring"),
                ch("Гл. 6", "Системы линейных уравнений", "linear_systems"),
            ),
        ),
        CatalogTextbook(
            id = "alg7_merzlyak",
            subject = SchoolSubject.ALGEBRA,
            gradeFrom = 7,
            gradeTo = 7,
            title = "Алгебра. 7 класс",
            authors = "Мерзляк А. Г., Полонский В. Б., Якир М. С.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Гл. 1", "Линейное уравнение с одной переменной", "linear_equations"),
                ch("Гл. 2", "Целые выражения. Степень и ФСУ", "algebraic_expressions", "powers", "polynomials", "factoring"),
                ch("Гл. 3", "Функции. Линейная функция", "linear_function"),
                ch("Гл. 4", "Системы линейных уравнений с двумя переменными", "linear_systems"),
            ),
        ),
        CatalogTextbook(
            id = "alg7_mordkovich",
            subject = SchoolSubject.ALGEBRA,
            gradeFrom = 7,
            gradeTo = 7,
            title = "Алгебра. 7 класс",
            authors = "Мордкович А. Г., Семёнов П. В.",
            publisher = "Мнемозина / Просвещение",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Гл. 1", "Математический язык. Математическая модель", "algebraic_expressions", "linear_equations"),
                ch("Гл. 2", "Линейная функция", "coordinate_plane", "linear_function"),
                ch("Гл. 3", "Системы двух линейных уравнений", "linear_systems"),
                ch("Гл. 4", "Степень с натуральным показателем", "powers"),
                ch("Гл. 5", "Одночлены и многочлены. ФСУ", "polynomials", "factoring"),
            ),
        ),
        CatalogTextbook(
            id = "alg8_makarychev",
            subject = SchoolSubject.ALGEBRA,
            gradeFrom = 8,
            gradeTo = 8,
            title = "Алгебра. 8 класс",
            authors = "Макарычев Ю. Н., Миндюк Н. Г. (под ред. Теляковского С. А.)",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Гл. 1", "Рациональные дроби", "fractions", "algebraic_expressions"),
                ch("Гл. 2", "Квадратные корни", "roots_radicals"),
                ch("Гл. 3", "Квадратные уравнения", "quadratic_equations"),
                ch("Гл. 4", "Неравенства", "inequalities"),
                ch("Гл. 5", "Степень с целым показателем", "powers"),
            ),
        ),
        CatalogTextbook(
            id = "alg8_merzlyak",
            subject = SchoolSubject.ALGEBRA,
            gradeFrom = 8,
            gradeTo = 8,
            title = "Алгебра. 8 класс",
            authors = "Мерзляк А. Г., Полонский В. Б., Якир М. С.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Гл. 1", "Рациональные выражения", "fractions", "powers"),
                ch("Гл. 2", "Квадратные корни. Действительные числа", "roots_radicals"),
                ch("Гл. 3", "Квадратные уравнения", "quadratic_equations"),
            ),
        ),
        CatalogTextbook(
            id = "alg8_mordkovich",
            subject = SchoolSubject.ALGEBRA,
            gradeFrom = 8,
            gradeTo = 8,
            title = "Алгебра. 8 класс",
            authors = "Мордкович А. Г.",
            publisher = "Мнемозина / Просвещение",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Гл. 1", "Алгебраические дроби", "fractions", "algebraic_expressions"),
                ch("Гл. 2", "Функция √x. Свойства квадратного корня", "roots_radicals"),
                ch("Гл. 3", "Квадратичная функция. Гипербола", "quadratic_function"),
                ch("Гл. 4", "Квадратные уравнения", "quadratic_equations"),
                ch("Гл. 5", "Неравенства", "inequalities"),
            ),
        ),
        CatalogTextbook(
            id = "alg9_makarychev",
            subject = SchoolSubject.ALGEBRA,
            gradeFrom = 9,
            gradeTo = 9,
            title = "Алгебра. 9 класс",
            authors = "Макарычев Ю. Н., Миндюк Н. Г. (под ред. Теляковского С. А.)",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Гл. 1", "Квадратичная функция и квадратные неравенства", "quadratic_function", "quadratic_equations", "inequalities"),
                ch("Гл. 2", "Уравнения и неравенства с одной переменной", "quadratic_equations", "inequalities"),
                ch("Гл. 3", "Уравнения и системы уравнений с двумя переменными", "linear_systems"),
                ch("Гл. 4", "Арифметическая и геометрическая прогрессии", "arithmetic_progression", "geometric_progression"),
                ch("Гл. 5", "Элементы комбинаторики и теории вероятностей", "combinatorics_prob"),
            ),
        ),
        CatalogTextbook(
            id = "alg9_merzlyak",
            subject = SchoolSubject.ALGEBRA,
            gradeFrom = 9,
            gradeTo = 9,
            title = "Алгебра. 9 класс",
            authors = "Мерзляк А. Г., Полонский В. Б., Якир М. С.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Гл. 1", "Неравенства", "inequalities"),
                ch("Гл. 2", "Квадратичная функция и системы уравнений", "quadratic_function", "linear_systems"),
                ch("Гл. 3", "Элементы прикладной математики и проценты", "percents", "combinatorics_prob"),
                ch("Гл. 4", "Числовые последовательности и прогрессии", "arithmetic_progression", "geometric_progression"),
            ),
        ),
        CatalogTextbook(
            id = "alg10_11_alimov",
            subject = SchoolSubject.ALGEBRA,
            gradeFrom = 10,
            gradeTo = 11,
            title = "Алгебра и начала математического анализа. 10–11 классы",
            authors = "Алимов Ш. А., Колягин Ю. М., Ткачёва М. В.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Гл. 1", "Действительные числа и степени", "powers", "roots_radicals"),
                ch("Гл. 2", "Показательная функция", "powers"),
                ch("Гл. 3", "Логарифмическая функция и логарифмы", "logarithms"),
                ch("Гл. 4", "Тригонометрические формулы и уравнения", "trigonometry_basic", "trig_equations"),
                ch("Гл. 5", "Производная и её геометрический смысл", "derivatives"),
                ch("Гл. 6", "Применение производной к исследованию функций", "derivatives", "extrema_optimization"),
                ch("Гл. 7", "Первообразная и интеграл", "integrals"),
            ),
        ),
        CatalogTextbook(
            id = "alg10_11_mordkovich",
            subject = SchoolSubject.ALGEBRA,
            gradeFrom = 10,
            gradeTo = 11,
            title = "Алгебра и начала математического анализа. 10–11 классы",
            authors = "Мордкович А. Г., Семёнов П. В.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Гл. 1", "Тригонометрические функции и уравнения", "trigonometry_basic", "trig_equations"),
                ch("Гл. 2", "Производная и её применения", "derivatives", "extrema_optimization"),
                ch("Гл. 3", "Степени, корни, показательная и логарифмическая функции", "powers", "logarithms"),
                ch("Гл. 4", "Первообразная и интеграл", "integrals"),
            ),
        ),

        // ==================== ГЕОМЕТРИЯ 7–11 ====================
        CatalogTextbook(
            id = "geom7_9_atanasyan",
            subject = SchoolSubject.GEOMETRY,
            gradeFrom = 7,
            gradeTo = 9,
            title = "Геометрия. 7–9 классы",
            authors = "Атанасян Л. С., Бутузов В. Ф., Кадомцев С. Б.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Гл. 1–2", "Начальные геометрические сведения. Треугольники", "angles_lines", "triangles_basic"),
                ch("Гл. 3–4", "Параллельные прямые. Соотношения в треугольнике", "angles_lines", "triangles_basic"),
                ch("Гл. 5", "Четырёхугольники", "quadrilaterals"),
                ch("Гл. 6", "Площадь. Теорема Пифагора", "triangle_area", "pythagoras"),
                ch("Гл. 7", "Подобные треугольники. Тригонометрия прямоугольного треугольника", "triangles_basic", "trigonometry_basic"),
                ch("Гл. 8", "Окружность", "circles"),
                ch("Гл. 9–11", "Векторы. Метод координат. Скалярное произведение", "vectors_2d", "coordinate_plane"),
            ),
        ),
        CatalogTextbook(
            id = "geom7_9_merzlyak",
            subject = SchoolSubject.GEOMETRY,
            gradeFrom = 7,
            gradeTo = 9,
            title = "Геометрия. 7–9 классы",
            authors = "Мерзляк А. Г., Полонский В. Б., Якир М. С.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Раздел 1", "Простейшие геометрические фигуры и треугольники (7 кл.)", "angles_lines", "triangles_basic"),
                ch("Раздел 2", "Четырёхугольники, подобие, теорема Пифагора, площадь (8 кл.)", "quadrilaterals", "pythagoras", "triangle_area"),
                ch("Раздел 3", "Решение треугольников, правильные многоугольники, векторы (9 кл.)", "trigonometry_basic", "circles", "vectors_2d"),
            ),
        ),
        CatalogTextbook(
            id = "geom7_9_pogorelov",
            subject = SchoolSubject.GEOMETRY,
            gradeFrom = 7,
            gradeTo = 9,
            title = "Геометрия. 7–9 классы",
            authors = "Погорелов А. В.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("7 класс", "Свойства фигур, признаки равенства треугольников, параллельность", "angles_lines", "triangles_basic"),
                ch("8 класс", "Четырёхугольники, теорема Пифагора, декартовы координаты, векторы", "quadrilaterals", "pythagoras", "vectors_2d"),
                ch("9 класс", "Подобие, теоремы косинусов и синусов, площади фигур", "triangle_area", "trigonometry_basic", "circles"),
            ),
        ),
        CatalogTextbook(
            id = "geom10_11_atanasyan",
            subject = SchoolSubject.GEOMETRY,
            gradeFrom = 10,
            gradeTo = 11,
            title = "Геометрия. 10–11 классы (Стереометрия)",
            authors = "Атанасян Л. С., Бутузов В. Ф., Кадомцев С. Б.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Гл. 1–2", "Параллельность и перпендикулярность прямых и плоскостей", "stereometry"),
                ch("Гл. 3", "Многогранники (призма, пирамида)", "stereometry", "pythagoras", "triangle_area"),
                ch("Гл. 4–5", "Векторы и метод координат в пространстве", "vectors_2d", "stereometry"),
                ch("Гл. 6–7", "Цилиндр, конус, шар и объёмы тел", "stereometry"),
            ),
        ),

        // ==================== ВЕРОЯТНОСТЬ И СТАТИСТИКА 7–11 ====================
        CatalogTextbook(
            id = "prob7_9_vysotsky",
            subject = SchoolSubject.PROBABILITY,
            gradeFrom = 7,
            gradeTo = 9,
            title = "Вероятность и статистика. 7–9 классы",
            authors = "Высоцкий И. Р., Ященко И. В. (под ред. Ященко И. В.)",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Ч. 1", "Представление данных, таблицы, диаграммы, описательная статистика", "percents"),
                ch("Ч. 2", "Графы, случайные опыты и элементарные события", "combinatorics_prob"),
                ch("Ч. 3", "Вероятность события, сложение и умножение вероятностей", "combinatorics_prob", "fractions"),
                ch("Ч. 4", "Комбинаторика, перестановки, сочетания, геометрическая вероятность", "combinatorics_prob"),
            ),
        ),
        CatalogTextbook(
            id = "prob10_11_vysotsky",
            subject = SchoolSubject.PROBABILITY,
            gradeFrom = 10,
            gradeTo = 11,
            title = "Вероятность и статистика. 10–11 классы",
            authors = "Высоцкий И. Р., Ященко И. В.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Гл. 1", "Условная вероятность, формула Байеса и испытания Бернулли", "combinatorics_prob"),
                ch("Гл. 2", "Случайные величины, математическое ожидание и дисперсия", "combinatorics_prob"),
                ch("Гл. 3", "Закон больших чисел и нормальное распределение", "combinatorics_prob"),
            ),
        ),

        // ==================== ФИЗИКА 7–11 ====================
        CatalogTextbook(
            id = "phys7_peryshkin",
            subject = SchoolSubject.PHYSICS,
            gradeFrom = 7,
            gradeTo = 7,
            title = "Физика. 7 класс",
            authors = "Перышкин А. В., Иванов А. И.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Гл. 1", "Первоначальные сведения о строении вещества"),
                ch("Гл. 2", "Взаимодействие тел: движение, масса, плотность, силы", "linear_function", "ratios_proportions"),
                ch("Гл. 3", "Давление твёрдых тел, жидкостей и газов. Закон Архимеда"),
                ch("Гл. 4", "Работа и мощность. Энергия. Простые механизмы"),
            ),
        ),
        CatalogTextbook(
            id = "phys8_peryshkin",
            subject = SchoolSubject.PHYSICS,
            gradeFrom = 8,
            gradeTo = 8,
            title = "Физика. 8 класс",
            authors = "Перышкин А. В., Иванов А. И.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Гл. 1", "Тепловые явления. Количество теплоты", "linear_equations"),
                ch("Гл. 2", "Электрические явления. Закон Ома, работа и мощность тока", "ratios_proportions", "powers"),
                ch("Гл. 3", "Электромагнитные явления"),
                ch("Гл. 4", "Световые явления. Отражение и преломление света, линзы"),
            ),
        ),
        CatalogTextbook(
            id = "phys9_peryshkin",
            subject = SchoolSubject.PHYSICS,
            gradeFrom = 9,
            gradeTo = 9,
            title = "Физика. 9 класс",
            authors = "Перышкин А. В., Гутник Е. М.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Гл. 1", "Законы взаимодействия и движения тел (кинематика и законы Ньютона)", "quadratic_function", "vectors_2d"),
                ch("Гл. 2", "Механические колебания и волны. Звук"),
                ch("Гл. 3", "Электромагнитное поле и электромагнитные волны"),
                ch("Гл. 4", "Строение атома и атомного ядра"),
            ),
        ),
        CatalogTextbook(
            id = "phys7_9_belaga",
            subject = SchoolSubject.PHYSICS,
            gradeFrom = 7,
            gradeTo = 9,
            title = "Физика. 7–9 классы («Сферы»)",
            authors = "Белага В. В., Ломаченков И. А., Панебратцев Ю. А.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("7 кл.", "Движение, взаимодействие, давление, работа и энергия"),
                ch("8 кл.", "Теплота, постоянный ток, магнетизм и геометрическая оптика"),
                ch("9 кл.", "Механика, законы сохранения, колебания, волны и квантовые явления"),
            ),
        ),
        CatalogTextbook(
            id = "phys10_11_myakishev",
            subject = SchoolSubject.PHYSICS,
            gradeFrom = 10,
            gradeTo = 11,
            title = "Физика. 10–11 классы (базовый и углублённый уровни)",
            authors = "Мякишев Г. Я., Буховцев Б. Б., Сотский Н. Н., Чаругин В. М.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Раздел 1", "Механика: кинематика, динамика, законы сохранения", "derivatives", "vectors_2d"),
                ch("Раздел 2", "Молекулярная физика и термодинамика"),
                ch("Раздел 3", "Электродинамика: электростатика, постоянный ток, магнитное поле"),
                ch("Раздел 4", "Колебания и волны. Оптика. СТО"),
                ch("Раздел 5", "Квантовая физика, атом и ядро"),
            ),
        ),

        // ==================== ИНФОРМАТИКА 5–11 ====================
        CatalogTextbook(
            id = "inf5_6_bosova",
            subject = SchoolSubject.INFORMATICS,
            gradeFrom = 5,
            gradeTo = 6,
            title = "Информатика. 5–6 классы",
            authors = "Босова Л. Л., Босова А. Ю.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Ч. 1", "Информация вокруг нас, компьютер и кодирование данных"),
                ch("Ч. 2", "Моделирование, объекты, таблицы и схемы"),
                ch("Ч. 3", "Начала алгоритмизации и исполнители"),
            ),
        ),
        CatalogTextbook(
            id = "inf7_9_bosova",
            subject = SchoolSubject.INFORMATICS,
            gradeFrom = 7,
            gradeTo = 9,
            title = "Информатика. 7–9 классы",
            authors = "Босова Л. Л., Босова А. Ю.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Раздел 1", "Информация, кодирование и системы счисления", "powers"),
                ch("Раздел 2", "Математическая логика и таблицы истинности", "math_logic"),
                ch("Раздел 3", "Алгоритмизация и программирование (Python / КуМир)"),
                ch("Раздел 4", "Моделирование, графы, электронные таблицы и сети"),
            ),
        ),
        CatalogTextbook(
            id = "inf7_11_polyakov",
            subject = SchoolSubject.INFORMATICS,
            gradeFrom = 7,
            gradeTo = 11,
            title = "Информатика (базовый и углублённый курс)",
            authors = "Поляков К. Ю., Ерёмин Е. А.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Модуль 1", "Системы счисления, кодирование и теория информации", "powers", "logarithms"),
                ch("Модуль 2", "Алгебра логики и логические выражения", "math_logic"),
                ch("Модуль 3", "Алгоритмы, структуры данных, рекурсия и динамическое программирование"),
                ch("Модуль 4", "Базы данных, электронные таблицы и компьютерные сети"),
            ),
        ),

        // ==================== ХИМИЯ 8–11 ====================
        CatalogTextbook(
            id = "chem8_9_rudzitis",
            subject = SchoolSubject.CHEMISTRY,
            gradeFrom = 8,
            gradeTo = 9,
            title = "Химия. 8–9 классы",
            authors = "Рудзитис Г. Е., Фельдман Ф. Г.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Ч. 1", "Первоначальные химические понятия, строение атома и Периодический закон"),
                ch("Ч. 2", "Химическая связь. Основные классы неорганических соединений"),
                ch("Ч. 3", "Растворы, массовая доля и электролитическая диссоциация", "percents", "ratios_proportions"),
                ch("Ч. 4", "Химия неметаллов и металлов"),
            ),
        ),
        CatalogTextbook(
            id = "chem8_11_gabrielyan",
            subject = SchoolSubject.CHEMISTRY,
            gradeFrom = 8,
            gradeTo = 11,
            title = "Химия. 8–11 классы",
            authors = "Габриелян О. С., Остроумов И. Г., Сладков С. А.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("8–9 кл.", "Общая и неорганическая химия, расчёты по уравнениям реакций", "percents"),
                ch("10 кл.", "Органическая химия: углеводороды, кислород- и азотсодержащие соединения"),
                ch("11 кл.", "Общая химия: скорость реакций, химическое равновесие, ОВР, электролиз"),
            ),
        ),

        // ==================== БИОЛОГИЯ 5–11 ====================
        CatalogTextbook(
            id = "bio5_9_pasechnik",
            subject = SchoolSubject.BIOLOGY,
            gradeFrom = 5,
            gradeTo = 9,
            title = "Биология. 5–9 классы («Линия жизни»)",
            authors = "Пасечник В. В., Суматохин С. В., Каменский А. А.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("5–6 кл.", "Живой организм, строение клетки, ботаника и грибы"),
                ch("7–8 кл.", "Многообразие животных и анатомия человека"),
                ch("9 кл.", "Общие биологические закономерности, генетика и экология"),
            ),
        ),
        CatalogTextbook(
            id = "bio10_11_pasechnik",
            subject = SchoolSubject.BIOLOGY,
            gradeFrom = 10,
            gradeTo = 11,
            title = "Биология. 10–11 классы",
            authors = "Пасечник В. В., Каменский А. А., Сивоглазов В. И.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("10 кл.", "Молекулярная биология, цитология, метаболизм, генетика и селекция"),
                ch("11 кл.", "Эволюционное учение, антропогенез и экосистемы"),
            ),
        ),

        // ==================== РУССКИЙ ЯЗЫК 5–11 ====================
        CatalogTextbook(
            id = "rus5_9_ladyzhenskaya",
            subject = SchoolSubject.RUSSIAN,
            gradeFrom = 5,
            gradeTo = 9,
            title = "Русский язык. 5–9 классы",
            authors = "Ладыженская Т. А., Баранов М. Т., Тростенцова Л. А., Бархударов С. Г.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Раздел 1", "Фонетика, орфоэпия, лексика и морфемика"),
                ch("Раздел 2", "Морфология и орфография частей речи (5–7 кл.)"),
                ch("Раздел 3", "Синтаксис и пунктуация простого предложения (8 кл.)"),
                ch("Раздел 4", "Сложное предложение и подготовка к изложению/сочинению ОГЭ (9 кл.)"),
            ),
        ),
        CatalogTextbook(
            id = "rus10_11_rybchenkova",
            subject = SchoolSubject.RUSSIAN,
            gradeFrom = 10,
            gradeTo = 11,
            title = "Русский язык. 10–11 классы",
            authors = "Рыбченкова Л. М., Александрова О. М., Нарушевич А. Г.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Ч. 1", "Языковые нормы, орфография и морфология (задания тестовой части ЕГЭ)"),
                ch("Ч. 2", "Синтаксис, пунктуация, средства выразительности и сочинение ЕГЭ"),
            ),
        ),

        // ==================== ЛИТЕРАТУРА 5–11 ====================
        CatalogTextbook(
            id = "lit5_9_korovina",
            subject = SchoolSubject.LITERATURE,
            gradeFrom = 5,
            gradeTo = 9,
            title = "Литература. 5–9 классы",
            authors = "Коровина В. Я., Журавлёв В. П., Коровин В. И.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Ч. 1", "Фольклор, древнерусская литература и классика XVIII — первой половины XIX века"),
                ch("Ч. 2", "Русская литература второй половины XIX — XX века и анализ текста"),
            ),
        ),
        CatalogTextbook(
            id = "lit10_11_lebedev",
            subject = SchoolSubject.LITERATURE,
            gradeFrom = 10,
            gradeTo = 11,
            title = "Литература. 10–11 классы",
            authors = "Лебедев Ю. В., Чалмаев В. А., Зинин С. А.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("10 кл.", "Русская классика второй половины XIX века (Островский, Тургенев, Достоевский, Толстой, Чехов)"),
                ch("11 кл.", "Серебряный век и литература XX века. Сочинение"),
            ),
        ),

        // ==================== ИСТОРИЯ 5–11 ====================
        CatalogTextbook(
            id = "hist5_9_torkunov",
            subject = SchoolSubject.HISTORY,
            gradeFrom = 5,
            gradeTo = 9,
            title = "История России и Всеобщая история. 5–9 классы",
            authors = "Под ред. Мединского В. Р., Торкунова А. В., Карпова С. П.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("5 кл.", "История Древнего мира"),
                ch("6–7 кл.", "Средние века и История России с древнейших времён до конца XVI в."),
                ch("8 кл.", "История России и Нового времени (XVII–XVIII вв.)"),
                ch("9 кл.", "Российская империя в XIX — начале XX в."),
            ),
        ),
        CatalogTextbook(
            id = "hist10_11_medinsky",
            subject = SchoolSubject.HISTORY,
            gradeFrom = 10,
            gradeTo = 11,
            title = "История России и Всеобщая история. 10–11 классы (единый учебник)",
            authors = "Мединский В. Р., Торкунов А. В.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("10 кл.", "1914–1945 гг.: Первая мировая, Революция, СССР в 1920–30-е, Великая Отечественная война"),
                ch("11 кл.", "1945 г. — начало XXI века: СССР после войны, перестройка и современная Россия"),
            ),
        ),

        // ==================== ОБЩЕСТВОЗНАНИЕ 6–11 ====================
        CatalogTextbook(
            id = "soc6_11_bogolyubov",
            subject = SchoolSubject.SOCIAL,
            gradeFrom = 6,
            gradeTo = 11,
            title = "Обществознание. 6–11 классы",
            authors = "Боголюбов Л. Н., Лазебникова А. Ю., Городецкая Н. И.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Блок 1", "Человек и общество. Духовная культура"),
                ch("Блок 2", "Экономика"),
                ch("Блок 3", "Социальные отношения"),
                ch("Блок 4", "Политика и Конституция РФ"),
                ch("Блок 5", "Право"),
            ),
        ),

        // ==================== ГЕОГРАФИЯ 5–11 ====================
        CatalogTextbook(
            id = "geo5_9_alekseev",
            subject = SchoolSubject.GEOGRAPHY,
            gradeFrom = 5,
            gradeTo = 9,
            title = "География. 5–9 классы («Полярная звезда»)",
            authors = "Алексеев А. И., Николина В. В., Липкина Е. К.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("5–6 кл.", "План и карта, оболочки Земли: литосфера, гидросфера, атмосфера, биосфера"),
                ch("7 кл.", "Материки, океаны, народы и страны"),
                ch("8–9 кл.", "Природа, население и хозяйство регионов России"),
            ),
        ),
        CatalogTextbook(
            id = "geo10_11_gladkiy",
            subject = SchoolSubject.GEOGRAPHY,
            gradeFrom = 10,
            gradeTo = 11,
            title = "География. 10–11 классы",
            authors = "Гладкий Ю. Н., Николина В. В.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("10 кл.", "Политическая карта мира, природные ресурсы, население и мировое хозяйство"),
                ch("11 кл.", "Регионы и страны мира. Глобальные проблемы человечества"),
            ),
        ),

        // ==================== ИНОСТРАННЫЙ ЯЗЫК 5–11 ====================
        CatalogTextbook(
            id = "eng5_9_spotlight",
            subject = SchoolSubject.ENGLISH,
            gradeFrom = 5,
            gradeTo = 9,
            title = "Английский в фокусе (Spotlight). 5–9 классы",
            authors = "Ваулина Ю. Е., Дули Д., Подоляко О. Е., Эванс В.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Mod. 1–3", "Времена группы Simple и Continuous, повседневная лексика и чтение"),
                ch("Mod. 4–6", "Времена группы Perfect, модальные глаголы, словообразование"),
                ch("Mod. 7–8", "Страдательный залог (Passive Voice), косвенная речь, письмо и говорение"),
            ),
        ),
        CatalogTextbook(
            id = "eng10_11_spotlight",
            subject = SchoolSubject.ENGLISH,
            gradeFrom = 10,
            gradeTo = 11,
            title = "Английский в фокусе (Spotlight). 10–11 классы",
            authors = "Афанасьева О. В., Дули Д., Михеева И. В., Эванс В.",
            inCurrentFpu = false,
            chapters = listOf(
                ch("Mod. 1–4", "Грамматика и лексика формата ЕГЭ, условные предложения, герундий и инфинитив"),
                ch("Mod. 5–8", "Словообразование, письмо, эссе по графику/таблице и устная часть"),
            ),
        ),
    )

    private object NoBook

    private val podRedRe = Regex("(?i)^под\\s+ред(?:акцией|\\.)\\s*")
    private val splitTokensRe = Regex("[\\s,;()]+")
    private val nonLetterRe = Regex("[^А-Яа-яЁёA-Za-z-]")
    private val whitespaceRe = Regex("\\s+")
    private val authorStopWords = setOf("под", "ред", "др", "сост", "авт")
    private val defaultBookCache = ConcurrentHashMap<Pair<Int, SchoolSubject>, Any>()

    internal fun normalizeText(s: String): String =
        s.lowercase().replace('ё', 'е').trim()

    internal fun extractAuthorSurname(authors: String): String {
        val cleaned = authors
            .replace(podRedRe, "")
            .trim()
        for (raw in cleaned.split(splitTokensRe)) {
            val tok = raw.replace(nonLetterRe, "")
            val low = tok.lowercase()
            if (tok.length >= 3 && low !in authorStopWords) {
                return tok
            }
        }
        return ""
    }

    private fun normalizedSurname(authors: String): String =
        normalizeText(extractAuthorSurname(authors))

    private fun loadLegacyCovers(): Map<String, String> {
        val stream = ProgramCatalog::class.java.getResourceAsStream("/catalog/legacy_covers.tsv")
            ?: return emptyMap()
        val result = HashMap<String, String>()
        BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).useLines { lines ->
            lines.drop(1).forEach { line ->
                val parts = line.split('\t')
                if (parts.size >= 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                    result[parts[0].trim()] = parts[1].trim()
                }
            }
        }
        return result
    }

    private fun loadFpuRows(): List<CatalogTextbook> {
        val stream = ProgramCatalog::class.java.getResourceAsStream("/catalog/fpu_textbooks.tsv")
            ?: return emptyList()
        val out = ArrayList<CatalogTextbook>(1200)
        BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).useLines { lines ->
            lines.drop(1).forEach { line ->
                if (line.isBlank()) return@forEach
                val cols = line.split('\t')
                if (cols.size < 13) return@forEach
                val id = cols[0].trim()
                val subject = SchoolSubject.byId(cols[1].trim()) ?: SchoolSubject.OTHER
                val gFrom = cols[2].trim().toIntOrNull() ?: return@forEach
                val gTo = cols[3].trim().toIntOrNull() ?: return@forEach
                val title = cols[4].trim()
                val authors = cols[5].trim()
                val publisher = cols[6].trim().trim('«', '»', '"', '\'').ifBlank { "Просвещение" }
                val fpuNum = cols[7].trim()
                val language = cols[8].trim()
                val adaptive = cols[9].trim() == "1"
                val level = cols[10].trim()
                val parts = cols[11].trim().toIntOrNull()?.coerceAtLeast(1) ?: 1
                val coverUrl = cols[12].trim()
                if (id.isNotBlank() && title.isNotBlank() && gFrom in 1..11 && gTo in gFrom..11) {
                    out += CatalogTextbook(
                        id = id,
                        subject = subject,
                        gradeFrom = gFrom,
                        gradeTo = gTo,
                        title = title,
                        authors = authors,
                        publisher = publisher,
                        chapters = emptyList(),
                        fpuNumber = fpuNum,
                        inCurrentFpu = true,
                        adaptive = adaptive,
                        level = level,
                        language = language,
                        parts = parts,
                        coverUrl = coverUrl,
                    )
                }
            }
        }
        return out
    }

    /** Полный объединённый каталог: действующий ФПУ + кураторские учебники (с дедупликацией). */
    val textbooks: List<CatalogTextbook> by lazy {
        val legacyCovers = loadLegacyCovers()
        val fpuRows = loadFpuRows()
        val consumedFpuIds = HashSet<String>()

        val mergedCurated = curated.map { cur ->
            val curSurname = normalizedSurname(cur.authors)
            val legacyCover = legacyCovers[cur.id].orEmpty()
            val matches = if (curSurname.isNotBlank()) {
                fpuRows.filter { fpu ->
                    !fpu.adaptive &&
                        fpu.language.isBlank() &&
                        fpu.subject == cur.subject &&
                        cur.gradeFrom <= fpu.gradeTo &&
                        fpu.gradeFrom <= cur.gradeTo &&
                        normalizedSurname(fpu.authors) == curSurname
                }
            } else {
                emptyList()
            }

            if (matches.isNotEmpty()) {
                val primary = matches.firstOrNull { it.fpuNumber.startsWith("1.") } ?: matches.first()
                // Suppress FPU duplicates that share the same grade span or single-grade match
                matches.forEach { m ->
                    if (cur.gradeFrom == cur.gradeTo || (m.gradeFrom == cur.gradeFrom && m.gradeTo == cur.gradeTo)) {
                        consumedFpuIds += m.id
                    }
                }
                cur.copy(
                    inCurrentFpu = true,
                    fpuNumber = primary.fpuNumber,
                    level = primary.level.ifBlank { cur.level },
                    parts = primary.parts,
                    coverUrl = primary.coverUrl.ifBlank { legacyCover },
                )
            } else {
                cur.copy(
                    inCurrentFpu = false,
                    coverUrl = legacyCover,
                )
            }
        }

        val remainingFpu = fpuRows.filter { it.id !in consumedFpuIds }
        mergedCurated + remainingFpu
    }

    private val byIdMap: Map<String, CatalogTextbook> by lazy {
        textbooks.associateBy { it.id }
    }

    private val catalogComparator = compareByDescending<CatalogTextbook> { it.inCurrentFpu }
        .thenByDescending { !it.adaptive }
        .thenByDescending { it.language.isBlank() }
        .thenByDescending { it.chapters.isNotEmpty() }
        .thenByDescending { it.fpuNumber.startsWith("1.") }
        .thenBy { it.gradeFrom }
        .thenBy { it.title }

    fun byId(id: String?): CatalogTextbook? = if (id == null) null else byIdMap[id]

    fun forGradeAndSubject(grade: Int, subject: SchoolSubject): List<CatalogTextbook> {
        val exact = textbooks.filter { it.subject == subject && it.matchesGrade(grade) }
        val list = exact.ifEmpty { textbooks.filter { it.subject == subject } }
        val gradeAwareComparator = compareByDescending<CatalogTextbook> { it.inCurrentFpu }
            .thenByDescending { !it.adaptive }
            .thenByDescending { it.language.isBlank() }
            .thenByDescending { grade in 1..11 && it.gradeFrom == grade && it.gradeTo == grade }
            .thenByDescending { it.chapters.isNotEmpty() }
            .thenByDescending { it.fpuNumber.startsWith("1.") }
            .thenBy { it.gradeFrom }
            .thenBy { it.title }
        return list.sortedWith(gradeAwareComparator)
    }

    fun defaultTextbook(grade: Int, subject: SchoolSubject): CatalogTextbook? {
        val cached = defaultBookCache.computeIfAbsent(grade to subject) {
            forGradeAndSubject(grade, subject).firstOrNull() ?: NoBook
        }
        return cached as? CatalogTextbook
    }

    fun search(
        query: String,
        subject: SchoolSubject? = null,
        grade: Int? = null,
    ): List<CatalogTextbook> {
        val tokens = normalizeText(query)
            .split(whitespaceRe)
            .filter { it.isNotBlank() }

        return textbooks.asSequence()
            .filter { book ->
                (subject == null || book.subject == subject) &&
                    (grade == null || grade !in 1..11 || book.matchesGrade(grade))
            }
            .filter { book ->
                if (tokens.isEmpty()) return@filter true
                val hay = normalizeText(
                    "${book.title} ${book.authors} ${book.publisher} ${book.fpuNumber} ${book.language} ${book.subject.title} ${book.gradeLabel}"
                )
                tokens.all { tok -> hay.contains(tok) }
            }
            .sortedWith(catalogComparator)
            .toList()
    }
}
