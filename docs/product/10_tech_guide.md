# 10. Технический гид для владельца: как устроен, собирается и развивается проект

Этот документ написан так, чтобы ты мог **самостоятельно** понимать любую часть новой архитектуры, добавлять новые математические генераторы, править дизайн без его поломки и проверять сборки на эмуляторе.

---

## 1. Карта модулей репозитория

```text
nastavnik/
├── core/                 # Чистый Kotlin/JVM-модуль (без Android SDK, мгновенные тесты)
│   └── src/main/java/app/nastavnik/
│       ├── math/         # Детерминированное математическое ядро (Q, Expr, Answer, Figure, Misconceptions, Task, TaskBank)
│       │   └── generators/  # 12 генераторов задач (lin_eq, quad_eq, frac_ops, ..., log_basic)
│       ├── learn/        # Модель знаний (Curriculum 41 тема, TopicMatcher, Mastery BKT-lite, SessionPlanner, Diagnostic)
│       └── ...           # Существующие core-утилиты (NetworkPolicy, RichText parser и т.д.)
│
├── app/                  # Android-приложение (Jetpack Compose, Room, 2 flavor: mass и sirius)
│   └── src/main/java/app/nastavnik/
│       ├── data/         # Db.kt (Room v4, MIGRATION_3_4, AttemptEntity, MasteryEntity), SettingsRepo.kt
│       ├── learn/        # LearningRepo.kt — связка Room ↔ :core (запись попыток, чтение mastery, адаптивный план)
│       ├── ai/           # Prompts.kt ({LEARNER} + контекст ученика), CloudAccess.kt (клиент :gateway), AiError.kt
│       └── ui/learn/     # Все новые экраны массовой редакции:
│           ├── LearnKit.kt           # Единая дизайн-система (ProgressRing, MasteryBar, HeroCard, ActionTile, TopicFocusCard, BottomBar)
│           ├── TodayScreen.kt        # Главный экран «Сегодня»
│           ├── PracticeScreen.kt     # Тренировка / мини-проверка (ввод, VerdictPanel, пошаговый разбор, итог)
│           ├── ProfileSetupScreen.kt # 3-шаговый онбординг без API-ключа
│           ├── KnowledgeMapScreen.kt # Карта знаний + шторка блокеров
│           └── FigureView.kt         # Детерминированные Canvas-чертежи (Polygon, FunctionPlot)
│
├── gateway/              # Независимый Kotlin/JVM HTTP-шлюз (JDK 17 HttpServer + SQLite WAL + Dockerfile)
│   └── src/main/java/app/nastavnik/gateway/
│       ├── GatewayConfig.kt  # Конфигурация из ENV (UPSTREAM_BASE_URL, UPSTREAM_API_KEY, VISION_MODEL, TEXT_MODEL, квоты)
│       ├── QuotaStore.kt     # SQLite: SHA-256 токены устройств, дневные UTC-квоты, IP rate-limit
│       ├── GatewayServer.kt  # /healthz, /v1/device, /v1/models, /v1/chat/completions (JSON + SSE stream)
│       └── Main.kt           # Точка входа JAR/Docker
│
└── docs/                 # Продуктовая, архитектурная и бизнес-документация (01..11) + PRIVACY.md
```

### Разделение редакций (`mass` vs `sirius`)
- В `app/build.gradle.kts` заданы два flavor:
  - **`mass`** (`applicationId = "app.nastavnik.mass"`, `BuildConfig.MASS = true`, `1.6.0-dev` / `versionCode = 10600`) — массовая версия с `TodayScreen`, диагностикой, практикой, картой знаний, темой по умолчанию `SYSTEM` и отключённым неофициальным Edge TTS.
  - **`sirius`** (`BuildConfig.MASS = false`) — твоя личная версия для Университета «Сириус»; её стартовый экран, промт по умолчанию и все функции остались нетронутыми.

---

## 2. Как работает поток данных (офлайн и ИИ)

1. **Онбординг (`ProfileSetupScreen`):** ученик выбирает класс (5–12) и цель (`LearnerGoal`). Сохраняется в `SettingsRepo`. Никакой регистрации, разрешений и API-ключа не требуется.
2. **Диагностика / Тренировка (`PracticeScreen`):**
   - `SessionPlanner` берёт текущие `Mastery` из `LearningRepo` и составляет сессию: сначала интервальные повторения (+1/+3/+7 дней), затем слабые темы и их предпосылки (`GapTracer.blockers`), затем тему «на вырост».
   - Задачи генерируются локально через `TaskBank.generate(topicId, level, seed)` (0 ₽, мгновенно, без сети).
   - Ответ ученика сначала сверяется с `AnswerChecker`. Если неверно — вызывается `TaskDiagnoser` (проверяет список типовых ошибок мышления `Misconceptions` для этой задачи, например, «забыл поменять знак при переносе» или «сложил числители и знаменатели»).
   - Результат пишется в Room (`attempts` + обновление `mastery` по формуле BKT-lite).
3. **Связка с ИИ-наставником (`Prompts.kt` + `MentorSession.kt`):**
   - Когда ученик открывает тетрадь или жмёт «Фото решения», `Prompts.kt` подставляет класс/цель в `{LEARNER}` и добавляет блок «Что известно об ученике» (сильные темы, пробелы, частые ошибки мышления).
   - После ответа ИИ `MentorSession` передаёт мягкое свидетельство (`weight = 0.5`) обратно в `LearningRepo`, чтобы карта знаний учитывала и работу в тетради.
   - Если в сборке задан `GATEWAY_URL` и пользователь не ввёл свой ключ, `NastavnikApp` автоматически использует `CloudAccess.GatewayBackend` (лениво получает `device_token` через `POST /v1/device`, хранит его в `KeyStoreVault` и отправляет запросы на `nastavnik-auto`).

---

## 3. Дизайн-система массовой редакции (`LearnKit.kt`)

После переработки интерфейса все экраны `ui/learn/` подчиняются единым правилам из [LearnKit.kt](file:///home/egor/nastavnik/app/src/main/java/app/nastavnik/ui/learn/LearnKit.kt). Чтобы дизайн оставался чистым и современным при будущих правках, держись этих принципов:

1. **Смысловые цвета вместо серого «забора»:**
   - Используй токены темы `Palette`: `Accent` (главное действие), `Ok` / `OkSoft` (верно, освоено), `Error` / `ErrorSoft` (ошибка, пробел, блокер), `Theory` / `TheorySoft` (подсказка, разбор решения), `Surface` / `Paper` (подложки). Не хардкодь `Color(0x...)` в экранах.
2. **Готовые примитивы из `LearnKit.kt`:**
   - `ProgressRing` — круговой индикатор прогресса (минимум `46.dp`, если внутри текст процентов, иначе при системном шрифте 1.3× текст упрётся в дугу).
   - `MasteryBar` — горизонтальная полоса распределения тем (`освоено / в процессе / пробелы`).
   - `HeroCard` — главная градиентная карточка-фокус (одна на экран, чтобы взгляд сразу видел главное действие).
   - `ActionTile` — парные плитки действий (`maxLines = 2`, короткие названия до 2 слов).
   - `TopicFocusCard` — компактная карточка слабой темы в горизонтальной карусели.
   - `BottomBar` — прибитая к низу панель с `imePadding()` и `navigationBarsPadding()` (кнопки действий никогда не уезжают под клавиатуру).
3. **Иерархия и воздух:**
   - Один главный фокус на экране (на `TodayScreen` — карточка тренировки дня; на `PracticeScreen` — формулировка задачи без лишней рамки; на `VerdictPanel` — выезжающая снизу панель вердикта).
   - Проверяй каждый новый экран в **трёх режимах**: светлая тема, тёмная тема (`SYSTEM` по умолчанию в `mass`) и крупный системный шрифт `font_scale = 1.3`.

---

## 4. Пошаговая инструкция: как добавить новый генератор задач

Например, ты хочешь добавить генератор по теме «Квадратные неравенства» (`quad_ineq`):

1. **Убедись, что тема есть в `Curriculum.kt`** (`core/src/main/java/app/nastavnik/learn/Curriculum.kt`): проверь её `id`, `prerequisites` (предпосылки) и диапазон классов.
2. **Создай файл генератора** в `core/src/main/java/app/nastavnik/math/generators/QuadIneqGenerator.kt`, реализующий интерфейс `TaskGenerator`:
   - `override val topicId = "quad_ineq"`
   - `override val codePrefix = "QIN"` (уникальный 2–4-буквенный префикс для share-кодов!)
   - `override fun generate(level: Int, seed: Long): GeneratedTask` — используй **только** `kotlin.random.Random(seed)` (никакого `Math.random()` или `System.currentTimeMillis()`, иначе сломается детерминизм по коду!).
   - Верни `GeneratedTask` с:
     - `statement` (условие),
     - `expected: ExpectedAnswer` (точный ответ через `Q` / `Expr` / список),
     - `steps: List<String>` (пошаговое решение),
     - `hint: String` (короткая наводка без ответа),
     - `figure: Figure?` (опционально `Figure.Polygon` или `Figure.FunctionPlot` для `FigureView`),
     - `misconceptions: List<MisconceptionTrap>` — 2–4 ловушки типовых ошибок мышления со ссылками на ID из `Misconceptions.kt`.
3. **Зарегистрируй генератор** в `TaskBank.kt` (`val generators = listOf(..., QuadIneqGenerator)`).
4. **Запусти автоматический прогон 500 сидов:**
   ```bash
   ./gradlew --no-daemon :core:test
   ```
   Существующий тест `TaskBankTest` **автоматически** подхватит новый генератор и прогонит его на `3 уровня × 500 сидов = 1 500 задачах`, проверив детерминизм, самовалидацию, уникальность ловушек и кодирование/декодирование share-кода!

---

## 5. Полезные команды разработки, сборки и проверки

> **Совет по памяти:** на машине с ~7 ГБ свободной ОЗУ не запускай одновременно полную сборку Gradle и эмулятор Android. Сначала собери APK с `--no-daemon --max-workers=4`, затем запускай эмулятор.

```bash
# 1. Все юнит-тесты (ядро + шлюз + обе редакции Android)
./gradlew --no-daemon --max-workers=4 :core:test :gateway:test :app:testMassDebugUnitTest :app:testSiriusDebugUnitTest

# 2. Сборка debug и R8 release APK массовой редакции
./gradlew --no-daemon --max-workers=4 :app:assembleMassDebug :app:assembleMassRelease

# 3. Сборка с подключённым шлюзом :gateway
./gradlew --no-daemon --max-workers=4 -PgatewayUrl=https://api.yourdomain.ru :app:assembleMassRelease

# 4. Запуск :gateway локально в Docker (см. gateway/README.md)
docker build -t nastavnik-gateway -f gateway/Dockerfile .
docker run -p 8080:8080 \
  -e UPSTREAM_BASE_URL=https://generativelanguage.googleapis.com/v1beta/openai \
  -e UPSTREAM_API_KEY=YOUR_KEY \
  -e VISION_MODEL=gemini-3.8-flash \
  -e TEXT_MODEL=gemini-3.1-flash-lite \
  nastavnik-gateway

# 5. Установка и замер холодного старта на эмуляторе/телефоне
adb install -r app/build/outputs/apk/mass/release/app-mass-release.apk
adb shell am force-stop app.nastavnik.mass
adb shell am start -W -n app.nastavnik.mass/app.nastavnik.ui.MainActivity
```
