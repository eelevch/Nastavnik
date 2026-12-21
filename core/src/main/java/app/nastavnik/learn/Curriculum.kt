package app.nastavnik.learn

import app.nastavnik.math.TaskBank

/** Раздел программы по математике. */
enum class Section(val title: String) {
    ARITHMETIC("Арифметика"),
    ALGEBRA("Алгебра"),
    FUNCTIONS("Функции"),
    GEOMETRY("Геометрия"),
    CALCULUS("Начала анализа"),
    UNI("Вуз"),
}

/** Узел графа знаний: тема программы, классы (5..11, 12 = вуз), предпосылки и генераторы. */
data class Topic(
    val id: String,
    val title: String,
    val section: Section,
    val grades: IntRange,
    val prereqs: List<String> = emptyList(),
    val keywords: List<String> = emptyList(),
    val generators: List<String> = emptyList(),
)

/** Учебная программа (~41 тема) как направленный ациклический граф (DAG). */
object Curriculum {
    val topics: List<Topic> = listOf(
        // === Арифметика ===
        Topic(
            id = "natural_numbers",
            title = "Натуральные числа и порядок действий",
            section = Section.ARITHMETIC,
            grades = 5..6,
            keywords = listOf("натуральн", "порядок действий", "арифметик", "сложение", "умножение", "деление"),
        ),
        Topic(
            id = "divisibility",
            title = "Делимость, НОД и НОК",
            section = Section.ARITHMETIC,
            grades = 5..7,
            prereqs = listOf("natural_numbers"),
            keywords = listOf("делимост", "нод", "нок", "простые числа", "разложение на множители", "кратн"),
        ),
        Topic(
            id = "fractions",
            title = "Обыкновенные дроби",
            section = Section.ARITHMETIC,
            grades = 5..9,
            prereqs = listOf("divisibility"),
            keywords = listOf("дроб", "числител", "знаменател", "сокращен", "смешанн"),
            generators = listOf("frac_ops"),
        ),
        Topic(
            id = "decimals",
            title = "Десятичные дроби",
            section = Section.ARITHMETIC,
            grades = 5..9,
            prereqs = listOf("fractions"),
            keywords = listOf("десятичн", "округлен"),
        ),
        Topic(
            id = "negative_numbers",
            title = "Отрицательные числа и модуль",
            section = Section.ARITHMETIC,
            grades = 6..9,
            prereqs = listOf("natural_numbers"),
            keywords = listOf("отрицательн", "модуль", "знак числа", "целые числа"),
        ),
        Topic(
            id = "ratios_proportions",
            title = "Отношения и пропорции",
            section = Section.ARITHMETIC,
            grades = 6..9,
            prereqs = listOf("fractions", "decimals"),
            keywords = listOf("пропорц", "отношен", "масштаб"),
        ),
        Topic(
            id = "percents",
            title = "Проценты",
            section = Section.ARITHMETIC,
            grades = 6..11,
            prereqs = listOf("decimals", "ratios_proportions"),
            keywords = listOf("процент", "скидк", "наценк", "вклад", "концентрац"),
            generators = listOf("percent"),
        ),

        // === Алгебра ===
        Topic(
            id = "algebraic_expressions",
            title = "Алгебраические выражения и скобки",
            section = Section.ALGEBRA,
            grades = 7..9,
            prereqs = listOf("negative_numbers", "fractions"),
            keywords = listOf("раскрытие скобок", "подобные слагаем", "упрощение выражен", "алгебраическ"),
        ),
        Topic(
            id = "powers",
            title = "Степени и их свойства",
            section = Section.ALGEBRA,
            grades = 7..11,
            prereqs = listOf("negative_numbers", "algebraic_expressions"),
            keywords = listOf("степен", "показател", "основание степени", "стандартный вид"),
            generators = listOf("powers"),
        ),
        Topic(
            id = "polynomials",
            title = "Многочлены и формулы сокращённого умножения",
            section = Section.ALGEBRA,
            grades = 7..10,
            prereqs = listOf("algebraic_expressions", "powers"),
            keywords = listOf("многочлен", "одночлен", "разность квадратов", "квадрат суммы", "фсу"),
        ),
        Topic(
            id = "factoring",
            title = "Разложение многочленов на множители",
            section = Section.ALGEBRA,
            grades = 7..10,
            prereqs = listOf("polynomials"),
            keywords = listOf("разложение", "вынесение общего", "группировк"),
        ),
        Topic(
            id = "linear_equations",
            title = "Линейные уравнения",
            section = Section.ALGEBRA,
            grades = 7..10,
            prereqs = listOf("algebraic_expressions"),
            keywords = listOf("линейное уравнен", "линейные уравнен", "уравнение первой степени"),
            generators = listOf("lin_eq"),
        ),
        Topic(
            id = "linear_systems",
            title = "Системы линейных уравнений",
            section = Section.ALGEBRA,
            grades = 7..11,
            prereqs = listOf("linear_equations"),
            keywords = listOf("система уравнен", "метод подстановк", "метод сложен", "слау"),
            generators = listOf("sys2"),
        ),
        Topic(
            id = "roots_radicals",
            title = "Квадратные корни и иррациональность",
            section = Section.ALGEBRA,
            grades = 8..11,
            prereqs = listOf("powers"),
            keywords = listOf("квадратный корен", "арифметический корен", "иррациональн", "радикал"),
        ),
        Topic(
            id = "quadratic_equations",
            title = "Квадратные уравнения",
            section = Section.ALGEBRA,
            grades = 8..11,
            prereqs = listOf("linear_equations", "factoring", "roots_radicals"),
            keywords = listOf("квадратное уравнен", "квадратные уравнен", "дискриминант", "виета", "биквадратн"),
            generators = listOf("quad_eq"),
        ),
        Topic(
            id = "inequalities",
            title = "Неравенства и метод интервалов",
            section = Section.ALGEBRA,
            grades = 8..11,
            prereqs = listOf("linear_equations", "quadratic_equations"),
            keywords = listOf("неравенств", "метод интервалов", "интервал"),
        ),
        Topic(
            id = "arithmetic_progression",
            title = "Арифметическая прогрессия",
            section = Section.ALGEBRA,
            grades = 9..11,
            prereqs = listOf("linear_equations"),
            keywords = listOf("арифметическая прогресс", "разность прогресс", "последовательност"),
            generators = listOf("arith_prog"),
        ),
        Topic(
            id = "geometric_progression",
            title = "Геометрическая прогрессия",
            section = Section.ALGEBRA,
            grades = 9..11,
            prereqs = listOf("powers", "arithmetic_progression"),
            keywords = listOf("геометрическая прогресс", "знаменатель прогресс"),
        ),
        Topic(
            id = "logarithms",
            title = "Логарифмы и логарифмические уравнения",
            section = Section.ALGEBRA,
            grades = 10..12,
            prereqs = listOf("powers", "linear_equations"),
            keywords = listOf("логарифм", "десятичный логарифм", "натуральный логарифм", "одз логарифм"),
            generators = listOf("log_basic"),
        ),
        Topic(
            id = "combinatorics_prob",
            title = "Комбинаторика и теория вероятностей",
            section = Section.ALGEBRA,
            grades = 9..12,
            prereqs = listOf("fractions", "percents"),
            keywords = listOf("вероятност", "комбинаторик", "сочетан", "перестановк", "факториал", "событи"),
        ),

        // === Функции ===
        Topic(
            id = "coordinate_plane",
            title = "Координатная плоскость",
            section = Section.FUNCTIONS,
            grades = 6..9,
            prereqs = listOf("negative_numbers"),
            keywords = listOf("координатн", "абсцисс", "ординат", "декартов"),
        ),
        Topic(
            id = "linear_function",
            title = "Линейная функция и график прямой",
            section = Section.FUNCTIONS,
            grades = 7..11,
            prereqs = listOf("coordinate_plane", "linear_equations"),
            keywords = listOf("линейная функц", "угловой коэффициент", "график прямой", "прямая пропорциональн"),
            generators = listOf("linear_func"),
        ),
        Topic(
            id = "quadratic_function",
            title = "Квадратичная функция и парабола",
            section = Section.FUNCTIONS,
            grades = 8..11,
            prereqs = listOf("linear_function", "quadratic_equations"),
            keywords = listOf("квадратичная функц", "парабол", "вершина парабол"),
        ),
        Topic(
            id = "trigonometry_basic",
            title = "Основы тригонометрии",
            section = Section.FUNCTIONS,
            grades = 9..11,
            prereqs = listOf("pythagoras", "coordinate_plane"),
            keywords = listOf("тригонометр", "синус", "косинус", "тангенс", "котангенс", "радиан", "единичная окружност"),
        ),
        Topic(
            id = "trig_equations",
            title = "Тригонометрические уравнения",
            section = Section.FUNCTIONS,
            grades = 10..12,
            prereqs = listOf("trigonometry_basic", "quadratic_equations"),
            keywords = listOf("тригонометрическое уравнен", "арксинус", "арккосинус", "отбор корней"),
        ),

        // === Геометрия ===
        Topic(
            id = "angles_lines",
            title = "Углы и параллельные прямые",
            section = Section.GEOMETRY,
            grades = 7..9,
            prereqs = listOf("natural_numbers"),
            keywords = listOf("смежные угл", "вертикальные угл", "параллельные прям", "биссектрис", "перпендикуляр"),
        ),
        Topic(
            id = "triangles_basic",
            title = "Треугольники: равенство и подобие",
            section = Section.GEOMETRY,
            grades = 7..10,
            prereqs = listOf("angles_lines"),
            keywords = listOf("треугольник", "подобие", "равенство треугольн", "медиан", "высот", "равнобедренн"),
        ),
        Topic(
            id = "pythagoras",
            title = "Теорема Пифагора",
            section = Section.GEOMETRY,
            grades = 8..11,
            prereqs = listOf("triangles_basic", "roots_radicals"),
            keywords = listOf("пифагор", "гипотенуз", "катет", "прямоугольный треугольник"),
            generators = listOf("pythagoras"),
        ),
        Topic(
            id = "triangle_area",
            title = "Площадь треугольника и фигур",
            section = Section.GEOMETRY,
            grades = 8..11,
            prereqs = listOf("triangles_basic", "fractions"),
            keywords = listOf("площадь треугольн", "герон", "площадь фигур", "полупериметр"),
            generators = listOf("tri_area"),
        ),
        Topic(
            id = "quadrilaterals",
            title = "Четырёхугольники (параллелограмм, трапеция, ромб)",
            section = Section.GEOMETRY,
            grades = 8..11,
            prereqs = listOf("triangles_basic", "triangle_area"),
            keywords = listOf("параллелограмм", "трапец", "ромб", "четырехугольник", "прямоугольник"),
        ),
        Topic(
            id = "circles",
            title = "Окружность, хорды и касательные",
            section = Section.GEOMETRY,
            grades = 8..11,
            prereqs = listOf("triangles_basic", "pythagoras"),
            keywords = listOf("окружност", "хорд", "касательн", "вписанный угол", "центральный угол", "радиус", "диаметр"),
        ),
        Topic(
            id = "vectors_2d",
            title = "Векторы и скалярное произведение",
            section = Section.GEOMETRY,
            grades = 9..12,
            prereqs = listOf("coordinate_plane", "pythagoras"),
            keywords = listOf("вектор", "скалярное произведен", "коллинеарн", "длина вектор"),
        ),
        Topic(
            id = "stereometry",
            title = "Стереометрия: призмы, пирамиды, объёмы",
            section = Section.GEOMETRY,
            grades = 10..11,
            prereqs = listOf("pythagoras", "triangle_area", "circles"),
            keywords = listOf("стереометр", "призм", "пирамид", "цилиндр", "конус", "шар", "объем", "сечение"),
        ),

        // === Начала анализа ===
        Topic(
            id = "limits",
            title = "Пределы функций и последовательностей",
            section = Section.CALCULUS,
            grades = 11..12,
            prereqs = listOf("linear_function", "quadratic_function", "factoring"),
            keywords = listOf("предел", "лопитал", "бесконечно мал", "непрерывност", "замечательный предел"),
        ),
        Topic(
            id = "derivatives",
            title = "Производная и правила дифференцирования",
            section = Section.CALCULUS,
            grades = 10..12,
            prereqs = listOf("powers", "linear_function", "polynomials"),
            keywords = listOf("производн", "дифференцирован", "касательная к график", "скорость изменен"),
            generators = listOf("deriv_poly"),
        ),
        Topic(
            id = "extrema_optimization",
            title = "Экстремумы и исследование функций",
            section = Section.CALCULUS,
            grades = 10..12,
            prereqs = listOf("derivatives", "quadratic_equations", "inequalities"),
            keywords = listOf("экстремум", "максимум", "минимум", "критическая точк", "монотонност", "исследование функц"),
        ),
        Topic(
            id = "integrals",
            title = "Первообразная и интегралы",
            section = Section.CALCULUS,
            grades = 11..12,
            prereqs = listOf("derivatives"),
            keywords = listOf("интеграл", "первообразн", "ньютона-лейбница", "площадь криволинейн"),
        ),

        // === Вуз ===
        Topic(
            id = "matrices_determinants",
            title = "Матрицы, определители и метод Гаусса",
            section = Section.UNI,
            grades = 12..12,
            prereqs = listOf("linear_systems"),
            keywords = listOf("матриц", "определител", "детерминант", "гаусс", "обратная матриц", "ранг матриц"),
        ),
        Topic(
            id = "linear_spaces",
            title = "Линейные пространства и собственные значения",
            section = Section.UNI,
            grades = 12..12,
            prereqs = listOf("matrices_determinants", "vectors_2d"),
            keywords = listOf("линейное пространств", "базис", "собственные значен", "собственный вектор", "ортогональн"),
        ),
        Topic(
            id = "diff_equations",
            title = "Дифференциальные уравнения",
            section = Section.UNI,
            grades = 12..12,
            prereqs = listOf("derivatives", "integrals"),
            keywords = listOf("дифференциальное уравнен", "коши", "оду", "разделяющиеся переменн"),
        ),
        Topic(
            id = "math_logic",
            title = "Математическая логика и множества",
            section = Section.UNI,
            grades = 12..12,
            prereqs = listOf("combinatorics_prob"),
            keywords = listOf("матлогик", "квантор", "таблица истинност", "булева", "множеств", "индукц"),
        ),
    )

    val byId: Map<String, Topic> = topics.associateBy { it.id }

    fun get(id: String): Topic? = byId[id]

    /** Темы, входящие в диапазон для выбранного класса (1–4 → базовые темы 5 кл., 12 = вуз, 0 или 13 = все темы). */
    fun forGrade(grade: Int): List<Topic> = when {
        grade in 1..4 -> forGrade(5)
        grade in 5..11 -> topics.filter { it.grades.first <= grade && it.grades.last >= grade - 1 }
        grade == 12 -> topics.filter { 12 in it.grades || 11 in it.grades }
        else -> topics
    }

    /** Темы с детерминированными генераторами для выбранного класса. */
    fun practiceTopicsForGrade(grade: Int): List<Topic> =
        forGrade(grade).filter { it.generators.isNotEmpty() }.ifEmpty {
            topics.filter { it.generators.isNotEmpty() }
        }

    /** Глубина темы в графе предпосылок (0 — базовые без предпосылок). */
    fun depth(topicId: String): Int {
        val memo = HashMap<String, Int>()
        fun dfs(id: String): Int {
            memo[id]?.let { return it }
            val t = byId[id] ?: return 0
            val d = if (t.prereqs.isEmpty()) 0 else 1 + t.prereqs.maxOf { dfs(it) }
            memo[id] = d
            return d
        }
        return dfs(topicId)
    }

    /** Все транзитивные предпосылки темы. */
    fun allPrereqs(topicId: String): Set<String> {
        val visited = LinkedHashSet<String>()
        fun dfs(id: String) {
            val t = byId[id] ?: return
            for (p in t.prereqs) {
                if (visited.add(p)) dfs(p)
            }
        }
        dfs(topicId)
        return visited
    }

    /** Проверка целостности графа (используется в тестах). */
    fun validate(): List<String> {
        val errors = mutableListOf<String>()
        val ids = topics.map { it.id }.toSet()
        if (ids.size != topics.size) errors += "Дубликаты id тем"
        for (t in topics) {
            for (p in t.prereqs) {
                if (p !in ids) errors += "Неизвестная предпосылка '$p' у '${t.id}'"
            }
            for (g in t.generators) {
                val gen = TaskBank.byId[g]
                if (gen == null) errors += "Неизвестный генератор '$g' у '${t.id}'"
                else if (gen.topicId != t.id) errors += "Генератор '$g' привязан к '${gen.topicId}', а не к '${t.id}'"
            }
        }
        // Проверка отсутствия циклов (трёхцветный DFS)
        val color = HashMap<String, Int>()
        fun hasCycle(id: String): Boolean {
            color[id] = 1
            for (p in byId[id]?.prereqs.orEmpty()) {
                val c = color[p] ?: 0
                if (c == 1) return true
                if (c == 0 && hasCycle(p)) return true
            }
            color[id] = 2
            return false
        }
        for (t in topics) {
            if ((color[t.id] ?: 0) == 0 && hasCycle(t.id)) {
                errors += "Цикл в графе тем с участием '${t.id}'"
            }
        }
        return errors
    }
}
