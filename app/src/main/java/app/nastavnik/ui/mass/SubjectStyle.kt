package app.nastavnik.ui.mass

import androidx.compose.ui.graphics.Color
import app.nastavnik.program.SchoolSubject

/**
 * Яркие, контрастные цвета и типографические глифы (без эмодзи) для всех 27 школьных предметов.
 */
object SubjectStyle {

    fun color(subject: SchoolSubject): Color = when (subject) {
        SchoolSubject.MATH -> Color(0xFF1CB0F6)
        SchoolSubject.ALGEBRA -> Color(0xFF2563EB)
        SchoolSubject.GEOMETRY -> Color(0xFF00B894)
        SchoolSubject.PROBABILITY -> Color(0xFF6C5CE7)
        SchoolSubject.INFORMATICS -> Color(0xFF0F9D58)
        SchoolSubject.RUSSIAN -> Color(0xFFFF4B4B)
        SchoolSubject.LIT_READING -> Color(0xFFFF7A59)
        SchoolSubject.LITERATURE -> Color(0xFFE056A0)
        SchoolSubject.NATIVE_LANG -> Color(0xFFD6336C)
        SchoolSubject.NATIVE_LIT -> Color(0xFFBE4BDB)
        SchoolSubject.ENGLISH -> Color(0xFF7C3AED)
        SchoolSubject.WORLD -> Color(0xFF2ECC71)
        SchoolSubject.ORKSE -> Color(0xFFCA8A04)
        SchoolSubject.ODNKNR -> Color(0xFFB45309)
        SchoolSubject.HISTORY -> Color(0xFFD97706)
        SchoolSubject.SOCIAL -> Color(0xFF0891B2)
        SchoolSubject.GEOGRAPHY -> Color(0xFF0D9488)
        SchoolSubject.BIOLOGY -> Color(0xFF58CC02)
        SchoolSubject.PHYSICS -> Color(0xFF4F46E5)
        SchoolSubject.CHEMISTRY -> Color(0xFFEA580C)
        SchoolSubject.ASTRONOMY -> Color(0xFF1E3A8A)
        SchoolSubject.ART -> Color(0xFFEC4899)
        SchoolSubject.MUSIC -> Color(0xFF9333EA)
        SchoolSubject.TECH -> Color(0xFF64748B)
        SchoolSubject.PE -> Color(0xFF16A34A)
        SchoolSubject.OBZR -> Color(0xFFDC2626)
        SchoolSubject.OTHER -> Color(0xFF475569)
    }

    fun edgeColor(subject: SchoolSubject): Color = darkenEdge(color(subject), factor = 0.78f)

    /** Короткий выразительный типографический символ предмета (без эмодзи). */
    fun glyph(subject: SchoolSubject): String = when (subject) {
        SchoolSubject.MATH -> "÷×"
        SchoolSubject.ALGEBRA -> "x²"
        SchoolSubject.GEOMETRY -> "△"
        SchoolSubject.PROBABILITY -> "P"
        SchoolSubject.INFORMATICS -> "</>"
        SchoolSubject.RUSSIAN -> "Ая"
        SchoolSubject.LIT_READING -> "Чт"
        SchoolSubject.LITERATURE -> "§"
        SchoolSubject.NATIVE_LANG -> "Яз"
        SchoolSubject.NATIVE_LIT -> "Лт"
        SchoolSubject.ENGLISH -> "Aa"
        SchoolSubject.WORLD -> "Ом"
        SchoolSubject.ORKSE -> "Ор"
        SchoolSubject.ODNKNR -> "Од"
        SchoolSubject.HISTORY -> "XIX"
        SchoolSubject.SOCIAL -> "Ощ"
        SchoolSubject.GEOGRAPHY -> "N°"
        SchoolSubject.BIOLOGY -> "ДНК"
        SchoolSubject.PHYSICS -> "F=ma"
        SchoolSubject.CHEMISTRY -> "H₂O"
        SchoolSubject.ASTRONOMY -> "★"
        SchoolSubject.ART -> "ИЗО"
        SchoolSubject.MUSIC -> "♪"
        SchoolSubject.TECH -> "Тр"
        SchoolSubject.PE -> "Фк"
        SchoolSubject.OBZR -> "ОБЗР"
        SchoolSubject.OTHER -> "№"
    }

    /** Полное, но лаконичное название предмета для книжной полки (без рваных сокращений с точкой). */
    fun shelfTitle(subject: SchoolSubject): String = when (subject) {
        SchoolSubject.PROBABILITY -> "Вероятность"
        SchoolSubject.RUSSIAN -> "Русский язык"
        SchoolSubject.LIT_READING -> "Чтение"
        SchoolSubject.ENGLISH -> "Английский"
        SchoolSubject.WORLD -> "Окружающий мир"
        SchoolSubject.TECH -> "Технология"
        SchoolSubject.OTHER -> "Другое"
        else -> subject.title
    }
}
