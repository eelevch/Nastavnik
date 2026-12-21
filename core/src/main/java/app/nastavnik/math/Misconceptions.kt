package app.nastavnik.math

/** Типовая ошибка мышления: причина неверного ответа и что нужно повторить. */
data class Misconception(
    val id: String,
    val title: String,
    val explanation: String,
    val topicId: String,
    val remedyTopicId: String? = null,
)

/** Каталог диагностируемых ошибок мышления (понятный школьнику русский язык). */
object Misconceptions {
    val all: List<Misconception> = listOf(
        // Линейные уравнения
        Misconception(
            id = "sign_transfer",
            title = "Перенос слагаемого без смены знака",
            explanation = "При переносе слагаемого через знак «=» его знак обязательно меняется на противоположный.",
            topicId = "linear_equations",
            remedyTopicId = "negative_numbers",
        ),
        Misconception(
            id = "divide_inverted",
            title = "Деление наоборот (коэффициент на свободный член)",
            explanation = "В уравнении a·x = b нужно делить правую часть на коэффициент при x: x = b / a, а не a / b.",
            topicId = "linear_equations",
            remedyTopicId = "fractions",
        ),
        Misconception(
            id = "distribute_partial",
            title = "Скобки раскрыты не полностью",
            explanation = "Множитель перед скобкой умножается на каждое слагаемое внутри: a(x + b) = ax + ab.",
            topicId = "linear_equations",
            remedyTopicId = "algebraic_expressions",
        ),

        // Квадратные уравнения
        Misconception(
            id = "one_root_only",
            title = "Найден только один корень из двух",
            explanation = "При положительном дискриминанте у квадратного уравнения два корня: нужно учесть и «+√D», и «−√D».",
            topicId = "quadratic_equations",
            remedyTopicId = "quadratic_equations",
        ),
        Misconception(
            id = "vieta_sign",
            title = "Перепутаны знаки по теореме Виета",
            explanation = "Для x² + bx + c = 0 сумма корней равна −b (с противоположным знаком!), а произведение равно c.",
            topicId = "quadratic_equations",
            remedyTopicId = "linear_equations",
        ),
        Misconception(
            id = "disc_no_4",
            title = "Забыта четвёрка в дискриминанте",
            explanation = "Формула дискриминанта: D = b² − 4ac, а не b² − ac.",
            topicId = "quadratic_equations",
            remedyTopicId = "quadratic_equations",
        ),

        // Обыкновенные дроби
        Misconception(
            id = "add_num_den",
            title = "Сложены отдельно числители и знаменатели",
            explanation = "Дроби складывают и вычитают только после приведения к общему знаменателю — знаменатели не складываются.",
            topicId = "fractions",
            remedyTopicId = "divisibility",
        ),
        Misconception(
            id = "div_no_flip",
            title = "При делении вторая дробь не перевёрнута",
            explanation = "Деление на дробь заменяется умножением на обратную (перевёрнутую) дробь: (a/b) : (c/d) = (a/b) · (d/c).",
            topicId = "fractions",
            remedyTopicId = "fractions",
        ),
        Misconception(
            id = "frac_sign_error",
            title = "Ошибка со знаком при вычитании дробей",
            explanation = "Проверьте порядок вычитания числителей и знак результата.",
            topicId = "fractions",
            remedyTopicId = "negative_numbers",
        ),

        // Проценты
        Misconception(
            id = "percent_add",
            title = "Последовательные проценты просто сложили",
            explanation = "Второе изменение применяется к уже новой величине, а не к исходной: множители перемножаются.",
            topicId = "percents",
            remedyTopicId = "decimals",
        ),
        Misconception(
            id = "percent_only_delta",
            title = "Найдено только изменение, а не итоговое значение",
            explanation = "Вычислив процент от числа, не забудьте прибавить его к исходному (при росте) или вычесть (при скидке).",
            topicId = "percents",
            remedyTopicId = "percents",
        ),
        Misconception(
            id = "percent_wrong_direction",
            title = "Прибавили процент вместо вычитания (или наоборот)",
            explanation = "Внимательно проверьте формулировку: «увеличилось на p%» означает «+», «уменьшилось / скидка» — «−».",
            topicId = "percents",
            remedyTopicId = "percents",
        ),

        // Степени
        Misconception(
            id = "exp_mul_instead_add",
            title = "Показатели перемножили вместо сложения",
            explanation = "При умножении степеней с одинаковым основанием показатели складываются: aᵐ · aⁿ = aᵐ⁺ⁿ.",
            topicId = "powers",
            remedyTopicId = "powers",
        ),
        Misconception(
            id = "exp_add_instead_mul",
            title = "Показатели сложили при возведении степени в степень",
            explanation = "При возведении степени в степень показатели перемножаются: (aᵐ)ⁿ = aᵐ·ⁿ.",
            topicId = "powers",
            remedyTopicId = "powers",
        ),
        Misconception(
            id = "exp_div_add",
            title = "При делении степеней показатели сложили вместо вычитания",
            explanation = "При делении степеней с одинаковым основанием показатели вычитаются: aᵐ / aⁿ = aᵐ⁻ⁿ.",
            topicId = "powers",
            remedyTopicId = "negative_numbers",
        ),

        // Системы уравнений
        Misconception(
            id = "elim_sign",
            title = "Ошибка со знаком при сложении или вычитании уравнений",
            explanation = "При вычитании уравнений нужно поменять знак у каждого члена второго уравнения, включая правую часть.",
            topicId = "linear_systems",
            remedyTopicId = "linear_equations",
        ),
        Misconception(
            id = "coords_swapped",
            title = "Координаты x и y записаны в обратном порядке",
            explanation = "Решение системы записывают парой (x; y): сначала x, потом y.",
            topicId = "linear_systems",
            remedyTopicId = "linear_systems",
        ),

        // Арифметическая прогрессия
        Misconception(
            id = "n_instead_n_minus_1",
            title = "В формуле n-го члена взято n вместо (n − 1)",
            explanation = "От первого члена до n-го ровно (n − 1) шагов: aₙ = a₁ + (n − 1)·d.",
            topicId = "arithmetic_progression",
            remedyTopicId = "linear_equations",
        ),
        Misconception(
            id = "sum_forgot_half",
            title = "Забыто деление на 2 в сумме прогрессии",
            explanation = "Сумма первых n членов: Sₙ = (a₁ + aₙ) · n / 2.",
            topicId = "arithmetic_progression",
            remedyTopicId = "arithmetic_progression",
        ),

        // Производная многочлена
        Misconception(
            id = "no_exp_factor",
            title = "Степень уменьшена, но не вынесена множителем",
            explanation = "По правилу (xⁿ)′ = n·xⁿ⁻¹ старый показатель степени становится множителем перед x.",
            topicId = "derivatives",
            remedyTopicId = "powers",
        ),
        Misconception(
            id = "const_deriv_nonzero",
            title = "Константа осталась в производной",
            explanation = "Производная любого постоянного числа равна нулю: (C)′ = 0.",
            topicId = "derivatives",
            remedyTopicId = "derivatives",
        ),

        // Теорема Пифагора
        Misconception(
            id = "leg_as_hyp",
            title = "Катеты и гипотенуза перепутаны в теореме Пифагора",
            explanation = "Квадрат гипотенузы равен сумме квадратов катетов: c² = a² + b². Чтобы найти катет, из квадрата гипотенузы вычитают квадрат другого катета.",
            topicId = "pythagoras",
            remedyTopicId = "powers",
        ),
        Misconception(
            id = "sum_not_squares",
            title = "Сложены (или вычтены) длины сторон без возведения в квадрат",
            explanation = "В теореме Пифагора складываются квадраты сторон (a² + b² = c²), а не сами стороны.",
            topicId = "pythagoras",
            remedyTopicId = "powers",
        ),

        // Площадь треугольника
        Misconception(
            id = "forgot_half",
            title = "Забыт множитель 1/2 в формуле площади треугольника",
            explanation = "Площадь треугольника равна половине произведения основания на высоту: S = ½ · a · h.",
            topicId = "triangle_area",
            remedyTopicId = "fractions",
        ),
        Misconception(
            id = "used_perimeter",
            title = "Сложены основание и высота вместо умножения",
            explanation = "Площадь находится умножением основания на высоту и делением на 2, а не сложением.",
            topicId = "triangle_area",
            remedyTopicId = "triangle_area",
        ),

        // Линейная функция
        Misconception(
            id = "slope_inverted",
            title = "Угловой коэффициент вычислен как Δx / Δy вместо Δy / Δx",
            explanation = "Угловой коэффициент k показывает изменение y на единицу x: k = (y₂ − y₁) / (x₂ − x₁).",
            topicId = "linear_function",
            remedyTopicId = "fractions",
        ),
        Misconception(
            id = "slope_sign_wrong",
            title = "Ошибка со знаком коэффициента или свободного члена b",
            explanation = "Проверьте знаки разностей (y₂ − y₁) и (x₂ − x₁) в одном и том же порядке точек.",
            topicId = "linear_function",
            remedyTopicId = "negative_numbers",
        ),

        // Логарифмы
        Misconception(
            id = "log_sum_split",
            title = "Логарифмы перемножили вместо сложения (или применили не то свойство)",
            explanation = "Сумма логарифмов равна логарифму произведения: logₐ(x) + logₐ(y) = logₐ(x·y), а разность — логарифму частного.",
            topicId = "logarithms",
            remedyTopicId = "powers",
        ),
        Misconception(
            id = "log_div_instead_pow",
            title = "Аргумент просто разделили на основание логарифма",
            explanation = "logₐ(b) — это показатель степени, в которую нужно возвести a, чтобы получить b (а не b / a).",
            topicId = "logarithms",
            remedyTopicId = "powers",
        ),
    )

    val byId: Map<String, Misconception> = all.associateBy { it.id }

    fun get(id: String): Misconception? = byId[id]
}
