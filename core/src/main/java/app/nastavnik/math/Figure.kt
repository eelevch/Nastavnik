package app.nastavnik.math

/** Точка на плоскости в произвольных математических координатах. */
data class Point2D(val x: Double, val y: Double)

/** Детерминированная схема или график для отображения в Canvas без WebView и ИИ. */
sealed interface Figure {
    /** Многоугольник (треугольник и т. п.) с подписями вершин, сторон и прямым углом. */
    data class Polygon(
        val points: List<Point2D>,
        val vertexLabels: List<String>,
        val sideLabels: List<String?>,
        val rightAngleAt: Int? = null,
    ) : Figure

    /** График функции y = f(x) на отрезке [xMin, xMax] с отмеченными точками. */
    data class FunctionPlot(
        val expr: String,
        val xMin: Double,
        val xMax: Double,
        val marks: List<Pair<Double, Double>> = emptyList(),
    ) : Figure
}
