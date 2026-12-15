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
| 1D | `app/src/main/java/app/nastavnik/ai/Prompts.kt` | Аддитивные `CHILD_SAFETY`, `MASS_DEFAULT_GRADE`, `MASS_MENTOR_TEMPLATE`, `MASS_CLEAN_TEMPLATE`, `massLearnerPhrase`, `massCleanSystem` | Существующие шаблоны и методы Сириуса не изменены |
| 1D | `app/src/main/java/app/nastavnik/session/MentorSession.kt`, `CleanSession.kt` | Ветки `if (BuildConfig.MASS)` выбирают школьные шаблоны и игнорируют `customSystemPrompt` | Сириус использует прежние промпты и `customSystemPrompt` |
| 1D | `app/src/main/java/app/nastavnik/ui/HistoryScreen.kt` | Под `BuildConfig.MASS` скрываются `coach:` диалоги из списка чистовиков/задач | В Сириусе список отображается без фильтрации |
| 1E | `app/src/main/java/app/nastavnik/ui/NotebookController.kt` | Под `BuildConfig.MASS` контекст наставника ограничен ≤ 1 предыдущей страницей, автопроверка ≥ 120 с и только при изменении версии страницы | В Сириусе поведение не изменено |
| 1F | `app/build.gradle.kts`, `NastavnikApp.kt`, `UpdateBanner.kt`, `SettingsExtra.kt`, `Updater.kt`, `ApkTrust.kt` | Флаг `BuildConfig.SELF_UPDATE = true`; в mass fail-closed проверка сертификата и строго `>` `versionCode`; `verify()` на IO; очистка старых APK; прогрев vault на IO и кэш `GatewayBackend` | Сириус сохраняет самообновление и прежнее поведение `ApkTrust`; `verify()` на IO улучшает плавность |
| 1F | `app/src/main/java/app/nastavnik/data/KeyStoreVault.kt`, `SettingsRepo.kt`, `Db.kt` | Запрет plaintext fallback только в mass; пропуск миграции при отсутствии `secure_settings.xml`; кэш ключей в mass и `aiReady: StateFlow`; `exportSchema = true` (только build-time JSON) | Для Сириуса логика хранилища, ключей и миграции БД не изменена |
| 1F | `app/src/main/java/app/nastavnik/ai/CloudAccess.kt` | Сброс токена шлюза и однократная перерегистрация при 401 | Шлюз активен только при `BuildConfig.MASS` |
| 1F | `app/src/main/java/app/nastavnik/data/BackupLayout.kt`, `Backup.kt` | Под `BuildConfig.MASS` включены `programs` и `covers/user_*`; восстановление через временную папку с подменой | Набор папок Сириуса неизменен; восстановление стало безопаснее при обрыве потока |
| 3 | `app/src/main/java/app/nastavnik/ui/MainActivity.kt` | В `ImportingScreen()` добавлена ветка `if (BuildConfig.MASS)` в теме `MassTheme` («Тихая полка»); синхронизированы сигнатуры вызовов `MassShell`, `SubjectScreen`, `MassSettingsScreen` | Ветка `else` Сириуса и навигация Сириуса не затронуты |
| 3 | `app/src/main/java/app/nastavnik/ui/CleanScreen.kt`, `HistoryScreen.kt`, `NotebookScreen.kt` | Ветки `if (BuildConfig.MASS)` убирают упоминание плавающей overlay-кнопки и раздела «Нейросеть» в пользу «в тетради» и «Настройки → ИИ-наставник» | Все строки Сириуса (`!BuildConfig.MASS`) оставлены один в один |
