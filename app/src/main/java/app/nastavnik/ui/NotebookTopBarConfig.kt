package app.nastavnik.ui

/**
 * Настраиваемые элементы верхней панели редактора конспекта.
 * Кнопки «Назад» (слева) и «Ещё ⋯» (справа) закреплены, остальные можно переставлять, добавлять и убирать.
 */
enum class NotebookBarItem(
    val id: String,
    val label: String,
    val shortLabel: String,
    val description: String,
) {
    TITLE("title", "Название и предмет", "Название", "Заголовок тетради и выбор предмета"),
    PAGES("pages", "Страницы (1/N)", "Стр.", "Переключение страниц и обзор всей тетради"),
    ADD_PAGE("add_page", "Новая страница", "+Стр.", "Быстро добавить лист после текущего"),
    LOCK("lock", "Фиксация листа", "Замок", "Защита от случайного сдвига и масштаба"),
    UNDO("undo", "Отменить", "Отмена", "Отменить последнее действие на листе"),
    REDO("redo", "Повторить", "Повтор", "Вернуть отменённое действие"),
    TOOL_BAR_TOGGLE("tool_bar", "Панель кистей", "Кисти", "Инструменты, фигуры, цвета и толщина в одной строке"),
    PAPER("paper", "Бумага листа", "Бумага", "Клетка, линейка, точки или чистый лист"),
    IMPORT("import", "Фото и PDF", "Импорт", "Добавить фотографии или PDF в тетрадь"),
    EXPORT_PDF("export_pdf", "Экспорт в PDF", "PDF", "Сохранить и отправить конспект как PDF"),
    AUTO_CHECK("auto_check", "Автопроверка", "Авто", "Тихая проверка листа наставником после паузы"),
    CLEAR("clear", "Очистить лист", "Очистить", "Стереть записи с текущей страницы"),
    AUDIO_INK("audio_ink", "Аудио-чернила", "Аудио", "Диктофон лекции с привязкой к штрихам"),
    CHAT("chat", "Чат наставника", "Чат", "Открыть или скрыть панель чата"),
    ;

    companion object {
        val DEFAULT_ORDER: List<NotebookBarItem> = listOf(
            TITLE,
            TOOL_BAR_TOGGLE,
            PAGES,
            ADD_PAGE,
            LOCK,
            UNDO,
            REDO,
            AUDIO_INK,
            CHAT,
        )

        private const val EMPTY_SENTINEL = "__empty__"

        fun byId(id: String): NotebookBarItem? = entries.firstOrNull { it.id == id }

        /** Декодирует сохранённый порядок элементов без дублей. Пустая строка -> раскладка по умолчанию. */
        fun decode(raw: String): List<NotebookBarItem> {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return DEFAULT_ORDER
            if (trimmed == EMPTY_SENTINEL) return emptyList()
            val out = ArrayList<NotebookBarItem>(entries.size)
            val seen = HashSet<NotebookBarItem>(entries.size)
            for (token in trimmed.split(',')) {
                val item = byId(token.trim()) ?: continue
                if (seen.add(item)) out += item
            }
            return out
        }

        fun encode(items: List<NotebookBarItem>): String {
            if (items.isEmpty()) return EMPTY_SENTINEL
            return items.distinct().joinToString(",") { it.id }
        }

        fun moveLeft(items: List<NotebookBarItem>, item: NotebookBarItem): List<NotebookBarItem> {
            val idx = items.indexOf(item)
            if (idx <= 0) return items
            return items.toMutableList().apply {
                removeAt(idx)
                add(idx - 1, item)
            }
        }

        fun moveRight(items: List<NotebookBarItem>, item: NotebookBarItem): List<NotebookBarItem> {
            val idx = items.indexOf(item)
            if (idx < 0 || idx >= items.lastIndex) return items
            return items.toMutableList().apply {
                removeAt(idx)
                add(idx + 1, item)
            }
        }

        fun addItem(items: List<NotebookBarItem>, item: NotebookBarItem): List<NotebookBarItem> {
            if (item in items) return items
            return items + item
        }

        fun removeItem(items: List<NotebookBarItem>, item: NotebookBarItem): List<NotebookBarItem> =
            items.filter { it != item }
    }
}
