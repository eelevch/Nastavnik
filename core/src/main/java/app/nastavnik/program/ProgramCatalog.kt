package app.nastavnik.program

/**
 * Предметы российской школьной программы (5–11 классы + вуз/самообразование).
 */
enum class SchoolSubject(
    val id: String,
    val title: String,
    val shortTitle: String,
    val grades: IntRange,
) {
    MATH("math", "Математика", "Матем.", 5..6),
    ALGEBRA("algebra", "Алгебра", "Алгебра", 7..11),
    GEOMETRY("geometry", "Геометрия", "Геом.", 7..11),
    PROBABILITY("probability", "Вероятность и статистика", "Вер. и стат.", 7..11),
    PHYSICS("physics", "Физика", "Физика", 7..11),
    INFORMATICS("informatics", "Информатика", "Информ.", 5..11),
    CHEMISTRY("chemistry", "Химия", "Химия", 8..11),
    BIOLOGY("biology", "Биология", "Биология", 5..11),
    RUSSIAN("russian", "Русский язык", "Русский", 5..11),
    LITERATURE("literature", "Литература", "Литер.", 5..11),
    HISTORY("history", "История", "История", 5..11),
    SOCIAL("social", "Обществознание", "Обществ.", 6..11),
    GEOGRAPHY("geography", "География", "Геогр.", 5..11),
    ENGLISH("english", "Английский язык", "Англ. яз.", 5..11),
    ;

    companion object {
        fun byId(id: String?): SchoolSubject? = entries.firstOrNull { it.id == id }

        fun forGrade(grade: Int): List<SchoolSubject> = when (grade) {
            in 5..11 -> entries.filter { grade in it.grades }
            else -> listOf(ALGEBRA, GEOMETRY, PROBABILITY, PHYSICS, INFORMATICS, CHEMISTRY, RUSSIAN, ENGLISH)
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
 * Не содержит охраняемых авторским правом текстов страниц или сканов — только название, авторов и структуру глав.
 */
data class CatalogTextbook(
    val id: String,
    val subject: SchoolSubject,
    val gradeFrom: Int,
    val gradeTo: Int,
    val title: String,
    val authors: String,
    val publisher: String = "Просвещение",
    val chapters: List<CatalogChapter>,
) {
    fun matchesGrade(grade: Int): Boolean =
        if (grade in 5..11) grade in gradeFrom..gradeTo else gradeTo >= 10
}

object ProgramCatalog {

    private fun ch(num: String, title: String, vararg topics: String) =
        CatalogChapter(number = num, title = title, topicIds = topics.toList())

    val textbooks: List<CatalogTextbook> = listOf(
        // ==================== МАТЕМАТИКА 5–6 ====================
        CatalogTextbook(
            id = "math5_vilenkin",
            subject = SchoolSubject.MATH,
            gradeFrom = 5,
            gradeTo = 5,
            title = "Математика. 5 класс",
            authors = "Виленкин Н. Я., Жохов В. И., Чесноков А. С.",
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
            chapters = listOf(
                ch("10 кл.", "Политическая карта мира, природные ресурсы, население и мировое хозяйство"),
                ch("11 кл.", "Регионы и страны мира. Глобальные проблемы человечества"),
            ),
        ),

        // ==================== АНГЛИЙСКИЙ ЯЗЫК 5–11 ====================
        CatalogTextbook(
            id = "eng5_9_spotlight",
            subject = SchoolSubject.ENGLISH,
            gradeFrom = 5,
            gradeTo = 9,
            title = "Английский в фокусе (Spotlight). 5–9 классы",
            authors = "Ваулина Ю. Е., Дули Д., Подоляко О. Е., Эванс В.",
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
            chapters = listOf(
                ch("Mod. 1–4", "Грамматика и лексика формата ЕГЭ, условные предложения, герундий и инфинитив"),
                ch("Mod. 5–8", "Словообразование, письмо, эссе по графику/таблице и устная часть"),
            ),
        ),
    )

    fun byId(id: String?): CatalogTextbook? = textbooks.firstOrNull { it.id == id }

    fun forGradeAndSubject(grade: Int, subject: SchoolSubject): List<CatalogTextbook> {
        val exact = textbooks.filter { it.subject == subject && it.matchesGrade(grade) }
        return exact.ifEmpty { textbooks.filter { it.subject == subject } }
    }

    fun defaultTextbook(grade: Int, subject: SchoolSubject): CatalogTextbook? =
        forGradeAndSubject(grade, subject).firstOrNull()
}
