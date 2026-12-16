# Аудит массовой редакции «Наставник» (база: `v1.8.0` / `26209ef`)

Сводный реестр замечаний из трёх независимых аудитов:
- **AI** — аудит ИИ-пайплайна и безопасности детей;
- **SEC** — аудит безопасности, хранения данных, архитектуры и производительности;
- **UI** — аудит интерфейса, навигации и доступности.

---

## CRITICAL

| ID | Источник | Файл:строка | Проблема | Статус | Причина / план |
|---|---|---|---|---|---|
| AI-C1 | AI | `ui/learn/GuidedCoachScreen.kt:663-688`, `ai/Prompts.kt:54-98,120-140`, `gateway/.../GatewayServer.kt:198-247` | Нет правил безопасности детей (18+, насилие, селфхарм, личные данные, prompt injection на фото) в промптах массовой версии | fixed | Фаза 1D: `Prompts.CHILD_SAFETY` во всех mass-промптах + `CoachPromptTest` |
| AI-C2 | AI | `ai/GigaChatClient.kt:235-271`, `ui/NotebookController.kt:908-909,1024-1043,1142-1145`, `session/CleanSession.kt:136-148` | Фото тетрадей несовершеннолетних не удаляются со Сбера (`/files/{id}/delete`); наставник тетради шлёт все страницы и автопроверку каждые 40 с | fixed | Фаза 1C/1E: удаление `/files/{id}/delete` в `finally`, контекст ≤ 1 предыдущей страницы в mass, автопроверка выкл. по умолчанию / ≥120 с + проверка изменения страницы |
| SEC-C1 | SEC | `app/src/mass/AndroidManifest.xml`, `NastavnikApp.kt:131-141`, `Updates.kt:22-55`, `ApkTrust.kt:57,63` | Самообновление с GitHub (`REQUEST_INSTALL_PACKAGES`), fail-open проверка подписи, сравнение `versionCode` допускает `==` | fixed | Фаза 1F: флаг `BuildConfig.SELF_UPDATE`, fail-closed `ApkTrust` и строго `>` `VERSION_CODE` в mass, `verify()` на IO, очистка старых APK; решение по RuStore/Play зафиксировано в документации |
| UI-1 | UI | `ui/learn/GuidedCoachScreen.kt:537-549` | Клавиатура перекрывает поле ввода в чате разбора ДЗ (нет `.imePadding()`) | fixed | Фаза 1D: добавлен `.imePadding()` в панель ввода `GuidedCoachScreen` |
| UI-2 / SEC-M2 | UI, SEC | `learn/ProgramRepo.kt:135-142,215-222`, `ui/mass/TextbookPickerScreen.kt:73-79` | Выбранный в режиме «Все классы» учебник молча откатывается к дефолтному при входе на экран | fixed | Фаза 1A: `SubjectProgram.pinned` + автотесты |
| UI-3 | UI | `ui/learn/ProfileSetupScreen.kt`, `ui/MainActivity.kt:205-207` | Системная кнопка «Назад» на шаге полки/диагностики первого запуска закрывает приложение | fixed | Фаза 1B: `BackHandler` в `ProfileSetupScreen` |

---

## MAJOR

| ID | Источник | Файл:строка | Проблема | Статус | Причина / план |
|---|---|---|---|---|---|
| AI-M1 | AI | `ui/learn/GuidedCoachScreen.kt:200-228`, `ai/Turns.kt:29-31`, `ai/GigaChatClient.kt:333-334` | После первого ответа с фото чат теряет условие задачи и переходит обратно на Lite без текста задания | fixed | Фаза 1D: `CoachPrompt` извлекает `УСЛОВИЕ:`, хранит в сообщении/Room и передаёт в историю |
| AI-M2 | AI | `ai/GigaChatClient.kt:59,117,197,221` | Протухший OAuth-токен GigaChat показывается как «неверный ключ» (401 не ретраится), expiry сравнивается с часами устройства | fixed | Фаза 1C: 1 ретрай при 401 + монотонные часы + тесты |
| AI-M3 | AI | `ai/Prompts.kt:54-57,120,153,209`, `session/MentorSession.kt:350` | Промпты наставника тетради и чистовика написаны для студента вуза, дефолтный класс расходится (0 vs 9), `customSystemPrompt` перебивает всё | fixed | Фаза 1D: `MASS_MENTOR_TEMPLATE`, `MASS_CLEAN_TEMPLATE`, `MASS_DEFAULT_GRADE = 7`, игнор `customSystemPrompt` в mass |
| AI-M4 | AI | `ai/GigaChatClient.kt:127`, `ai/Metered.kt:218,235` | `GigaChatClient.complete` не парсит `usage`, `Completion` не хранит фактически использованную модель (Pro/Max) | fixed | Фаза 1C: парсинг `usage`, `Completion.model`, учёт в `MeteredBackend` + тесты |
| AI-M5 | AI | `ui/learn/GuidedCoachScreen.kt:147,204,240,266` | Нет отмены запроса, таймаута, повтора при ошибке (фото теряется), пометки обрезанного ответа, raw `e.message`, история только в памяти | fixed | Фаза 1D: `Job` + «Остановить», `withTimeout(90_000)`, восстановление фото + «Повторить», проверка `stopReason`, сохранение в Room |
| AI-M6 | AI | `ai/GigaChatClient.kt` | Персональный ключ GigaChat допускает 1 одновременный запрос; параллельные вызовы ловят 429 с общим текстом | fixed | Фаза 1C: общий `Semaphore(1)` и понятный русский текст для 429 + тесты |
| AI-M7 | AI | `gateway/.../GatewayServer.kt:94` | Rate-limit шлюза доверяет клиентскому `X-Forwarded-For` | wontfix | Вне scope Android-приложения (зафиксировать в ограничениях) |
| SEC-M1 | SEC | `NastavnikApp.kt:206`, `data/SettingsRepo.kt:119,337-364,540-587`, `ui/mass/StudyHomeScreen.kt:83` | Keystore/Tink-миграция на главном потоке при каждом холодном старте; расшифровка ключа на каждой рекомпозиции | fixed | Фаза 1F: пропуск миграции без `secure_settings.xml`, прогрев vault и `forgetLksPassword()` на IO, кэш секретов + `aiReady: StateFlow<Boolean>` |
| SEC-M3 | SEC | `learn/ProgramRepo.kt:79-97` | Битый JSON молча затирается; нет `fd.sync()`; запись даже при no-op; I/O на главном потоке | fixed | Фаза 1A: бэкап `state.json.bad-<ts>`, `fd.sync()`, ранний выход при `next == cur`, IO-диспетчер + тесты |
| SEC-M4 | SEC | `data/BackupLayout.kt:9`, `data/Backup.kt:66-69` | В резервную копию не входят `programs` и `covers/user_*`; восстановление стирает данные до распаковки | fixed | Фаза 1F: добавлены `programs` и `covers/user_*` под `MASS`, распаковка во временную папку с подменой + JVM round-trip тест |
| SEC-M5 | SEC | `data/Db.kt:386,450` | `exportSchema = false` и `fallbackToDestructiveMigration` | fixed | Фаза 1F: включён `exportSchema = true`, схема `4.json` закоммичена; destructive fallback оставлен для совместимости с Sirius (в ограничениях) |
| SEC-M6 | SEC | `ui/MainActivity.kt:488-493,534-555` | Экспортируемая `MainActivity` принимает любой `screen` extra и `file://` URI | fixed | Фаза 1B: allowlist `MassRoute.fromIntentScreen` и фильтр `content:` URI в mass + тесты |
| SEC-M7 | SEC | `ai/CloudAccess.kt:82-96`, `NastavnikApp.kt:154-175` | Токен шлюза не сбрасывается при 401, не привязан к хосту, `GatewayBackend` пересоздаётся каждый вызов | fixed | Фаза 1F: сброс+перерегистрация на 401 + тест, ключ по хосту, кэш `GatewayBackend` в `NastavnikApp` |
| SEC-M8 | SEC | `learn/CoverRepo.kt:33-42,90,142,186` | Обложки декодируются до 1200px ARGB, кэш 12 МБ вымывается, нет дедупликации, негативного кэша, проверки офлайна/размера, хранятся в `filesDir` | fixed | Фаза 1F: ≤600px `RGB_565`, `memoryClass/16`, `Deferred` dedup, негативный кэш 10 мин, офлайн-проверка, `contentLength`, `followRedirects(false)`, `cacheDir/covers` + MockWebServer тесты |
| SEC-M9 / UI-18 | SEC, UI | `core/.../ProgramCatalog.kt:109,809-821,950-965`, `ui/mass/StudyHomeScreen.kt:311-312`, `TextbookPickerScreen.kt:77-80` | Фильтр/сортировка 1140+ учебников и компиляция Regex на каждой рекомпозиции и нажатии клавиши | fixed | Фаза 1A/1F: мемоизация `defaultTextbook`, precompiled Regex, `remember` в StudyHome, debounce 150 мс + `Dispatchers.Default` в Picker |
| SEC-M10 | SEC | `ui/learn/SberStudioConnect.kt:505-563,836-853` | JS-мост доступен всем фреймам/ориджинам; при отмене остаются куки Сбер ID; ключ остаётся в буфере обмена | fixed | Фаза 1F: `WebMessageListener` на `https://developers.sber.ru` + `isMainFrame`, очистка кук/WebStorage/WebView в `onDispose`, `clearPrimaryClip()` |
| UI-4/5/6/7 | UI | `ui/MainActivity.kt:187-428,608-616` | Нет стека назад — почти все экраны сбрасывают на главную или на вкладку Тетради; история чата не сохраняется | fixed | Фаза 1B + 1D: `MassNav`/`MassBackStack`/`MassRoot` и сохранение диалогов коуча в Room |
| UI-8 | UI | `ui/mass/MassShell.kt:102`, `ui/NotebooksScreen.kt` | Вкладка «Тетради» использует старый экран с двойным отступом снизу и пустым экраном при отсутствии данных | open | Фаза 3: новый `MassNotebooksScreen` |
| UI-9 | UI | `ui/learn/PracticeScreen.kt`, `KnowledgeMapScreen.kt`, `MathLabScreen.kt` | Mass-only экраны используют устаревший `paperBackdrop`/`InkButton`/`RoundIconButton` и `currentTask ?: return` | open | Фаза 3: перевод на `MassKit` v2, скелетоны и empty states |
| UI-10 | UI | `ui/learn/MassSettingsScreen.kt`, `ui/SettingsExtra.kt`, `ui/UpdateBanner.kt` | В `MassSettings` встроены устаревшие секции бэкапа и обновления в цветах `Brand` | open | Фаза 3: нативные mass-обёртки поверх `Backup`/`Updater` |
| UI-11 | UI | `ui/learn/MassSettingsScreen.kt`, `ui/SettingsScreen.kt`, `ui/AppearanceScreen.kt` | «Расширенные настройки» и «Оформление» ведут в экраны Сириуса с нерабочими опциями | open | Фаза 3: убрать `SETTINGS_ADVANCED` и `APPEARANCE` из маршрутов mass |
| UI-12 | UI | `ui/CleanScreen.kt:80,179-181`, `ui/HistoryScreen.kt:114`, `ui/NotebookScreen.kt:211`, `ui/learn/PracticeScreen.kt:503` | Упоминание удалённой плавающей кнопки, неверное название пункта настроек и несуществующего «кода задачи» | open | Фаза 3: правки текстов под `BuildConfig.MASS` и в `PracticeScreen` |
| UI-13 | UI | `ui/mass/SubjectScreen.kt:470,508` | «Свой PDF» и материалы открывают общий `HomeworkScreen` вместо тетради | open | Фаза 3: открытие прикреплённого PDF/фото как тетради |
| UI-14 | UI | `ui/mass/MassKit.kt` | Контрастность Duolingo-кнопок 2.09:1 – 2.98:1 (ниже WCAG AA 4.5:1) | fixed | Фаза 2: дизайн-система «Тихая полка» (`MassTokens`) + автотест `MassTokensContrastTest` (все пары ≥ 4.67:1) |
| UI-15 | UI | `ui/mass/MassKit.kt:325`, `SubjectScreen.kt:533`, `TextbookPickerScreen.kt:126`, `GuidedCoachScreen.kt:589` | Зоны нажатия < 48dp (44dp, 18dp, 20dp, ссылки без отступов) | open | Фаза 2/3: `minimumInteractiveComponentSize()` / ≥ 48dp везде |
| UI-16 | UI | `ui/mass/MassKit.kt`, `StudyHomeScreen.kt`, `SubjectScreen.kt` | Нет `selectable`/`toggleable` семантики, двойная озвучка таббара, `indication=null` без ripple | open | Фаза 2/3: корректные роли, `contentDescription = null` у иконок с текстом, ripple |
| UI-17 | UI | `ui/mass/MassKit.kt`, `SubjectScreen.kt`, `MassSettingsScreen.kt` | `maxLines=1` режет длинные русские заголовки и кнопки при крупном шрифте | open | Фаза 2/3: до 2 строк и проверка на `font_scale = 1.3` |

---

## MINOR

| ID | Источник | Файл:строка | Проблема | Статус | Причина / план |
|---|---|---|---|---|---|
| AI-m1 | AI | `data/KeyStoreVault.kt:105-128` | Fallback в открытые SharedPreferences при сбое Keystore | fixed | Фаза 1F: в mass без plaintext fallback, только в памяти + предупреждение в `MassSettingsScreen` |
| AI-m2 | AI | `ui/learn/SberStudioConnect.kt:108` | `checkKey` не предупреждает, если Pro недоступна (фото не будут работать) | open | Фаза 3: предупреждение в ручном вводе ключа |
| UI-20 | UI | `ui/mass/StudyHomeScreen.kt:107,166` | Быстрая камера всегда открывает Алгебру вместо последнего предмета | fixed | Фаза 1D: `lastCoachSubject` в `ProgramState`, быстрая камера передаёт `null` |
| UI-21 | UI | `ui/mass/SubjectScreen.kt:318,365-372,535` | «Помочь с ДЗ» с иконкой камеры не открывает камеру; `statusMsg` не скрывается; удаление материалов без подтверждения | open | Фаза 3: шит выбора (камера/галерея/текст), автоскрытие 4с, диалог удаления |
| UI-22 | UI | `ui/mass/StudyHomeScreen.kt:400` | Захардкожено «27 всего» | open | Фаза 3: использовать `SchoolSubject.entries.size` |
| UI-23 | UI | `ui/learn/PracticeScreen.kt:186`, `KnowledgeMapScreen.kt:77` | `aiReady` не обновляется после подключения ИИ | fixed | Фаза 1F: переведены на `settings.aiReady` StateFlow |
| UI-24 | UI | `ui/learn/GuidedCoachScreen.kt:105-106` | Неиспользуемые параметры `onOpenLab`/`onOpenPractice` | fixed | Фаза 1D: удалены неиспользуемые параметры |
| UI-25 | UI | `ui/mass/SubjectScreen.kt`, `MassSettingsScreen.kt` | M3-диалоги и поля используют цвета `Brand` вместо `MassPalette` | fixed | Фаза 2: `MassTheme` оборачивает `MassRoot` с полным `ColorScheme` и `MassTypography` |
| UI-26 | UI | `ui/learn/MassSettingsScreen.kt:326` | Переключатель «Режим экрана» не влияет на `MassShell` | open | Фаза 3: убрать из mass |
| SEC-m1 | SEC | `app/src/main/AndroidManifest.xml:26-66` | `<queries>` для LAUNCHER/HOME/SEND в mass | wontfix | Зафиксировать в ограничениях; удаление через manifest merger требует проверки совместимости |
| SEC-m2 | SEC | `app/build.gradle.kts` | Локальная release-сборка без секретов подписывается `debug.keystore` | wontfix | Проверить и явно задокументировать в `04_readiness.md` (решение по ключу подписи — за пользователем) |
