# Реестр изменений в общих (shared) файлах

Все изменения в файлах, которые также участвуют в сборке Сириуса (`BuildConfig.MASS == false`), должны быть строго:
- (a) внутри ветки `if (BuildConfig.MASS)`, или
- (b) чисто аддитивным API (новые константы, функции или поля со значениями по умолчанию), или
- (c) внутренним исправлением клиента `GigaChatClient.kt` / мемоизацией в `core/ProgramCatalog.kt` без изменения поведения.

Неприкосновенные файлы Сириуса: `ui/Theme.kt`, `ui/PhoneShell.kt`, `ui/TabletShell.kt`, `ui/HomeScreen.kt`, `versionName`/`versionCode` Сириуса.

| Фаза | Файл | Характер изменения | Почему безопасно для Сириуса |
|---|---|---|---|
| 1A | `core/src/main/java/app/nastavnik/program/ProgramCatalog.kt` | Мемоизация `defaultTextbook` в `ConcurrentHashMap` и предкомпиляция `Regex` | Чистая оптимизация без изменения поведения |
| 1B | `app/src/main/java/app/nastavnik/ui/MainActivity.kt` | Ветка `if (BuildConfig.MASS)` делегирует в `MassRoot` с `MassBackStack`, allowlist интентов и фильтр `content:` URI | Ветки Сириуса не затронуты, выполняются по-прежнему |
| 1C | `app/src/main/java/app/nastavnik/ai/AiBackend.kt`, `Metered.kt` | Аддитивное поле `Completion.model: String? = null`; `MeteredBackend` берёт `c.model ?: request.modelId` | Значение по умолчанию `null` — для Claude/Gemini/OpenAI поведение не меняется |
| 1C | `app/src/main/java/app/nastavnik/ai/GigaChatClient.kt` | 401-ретрай, монотонные часы, удаление `/files/{id}/delete`, парсинг `usage`, `Semaphore(1)`, текст 429 | Внутреннее исправление надёжности клиента GigaChat |
