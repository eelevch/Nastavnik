# Статус переработки массовой версии «Наставник»

Ветка: `feature/mass-overhaul` (от `v1.8.0` / `26209ef`).

## Фаза 0: база и документация
- [x] Создана ветка `feature/mass-overhaul` от `v1.8.0`
- [x] Базовый прогон тестов: **578 / 578** (`:core:test` 80, `:gateway:test` 4, `:app:testMassDebugUnitTest` 247, `:app:testSiriusDebugUnitTest` 247)
- [x] Созданы `00_audit.md`, `01_status.md`, `02_design_system.md`, `05_shared_changes.md`
- [x] Коммит Phase 0

## Фаза 1: корректность, данные, безопасность ИИ и защита
- [x] 1A. Целостность данных программы (`ProgramRepo`, `ProgramCatalog`, `StudyHome`) + тесты
- [x] 1B. Навигация массовой редакции со стеком назад (`MassNav`, `MassRoot`, `MainActivity`, `ProfileSetup`) + тесты
- [x] 1C. Исправления клиента GigaChat (401 retry, monotonic clock, delete files, usage/model, Semaphore(1), 429) + тесты
- [x] 1D. Безопасность детей, школьные промпты, устойчивый коуч и история в Room + тесты
- [x] 1E. Ограничение стоимости наставника тетради в mass
- [x] 1F. Безопасность и производительность (self-update, SettingsRepo/KeyStoreVault, CloudAccess, SberStudioConnect, Backup, CoverRepo, Room schema, Picker debounce) + тесты
- [x] **CHECKPOINT 1**: все коммиты Фазы 1 проверены юнит-тестами и собраны (mass + sirius), ветка запушена в origin

## Фаза 2: дизайн-система v2 «Тихая полка»
- [x] `MassTokens` + `MassPalette` + `MassTheme` + Onest-типографика + компоненты в `MassKit.kt`
- [x] `MassTokensContrastTest` (WCAG AA ≥ 4.5:1 в светлой и тёмной темах)

## Фаза 3: переработка экранов и доступность
- [x] `StudyHomeScreen` (Учёба)
- [x] `SubjectScreen`
- [x] `TextbookPickerScreen`
- [x] `GuidedCoachScreen` + `CoachHistoryScreen` (подключён в `MassRoot`)
- [x] `MassNotebooksScreen` (Тетради)
- [x] `MeScreen` (Я)
- [x] `MassSettingsScreen`
- [x] `ProfileSetupScreen`
- [x] `PracticeScreen`, `KnowledgeMapScreen`, `MathLabScreen`
- [x] Масс-правки текстов в `CleanScreen`, `HistoryScreen`, `NotebookScreen` и рестайлинг `ImportingScreen` под `MassKit`
- [x] Прогрессивное аппаратное размытие `MassBottomBar` (`36.dp` `BlurEffect`, как в `TabRowBar` Сириуса)
- [x] Проход доступности (48dp, семантика, 0 хитов `ExtraBold`/`Chunky*`/`paperBackdrop`)
- [x] **CHECKPOINT 2**: release APK + полный набор живых скриншотов + push в `eelevch/Nastavnik-Mass` (private) и `origin/feature/mass-overhaul`

## Фаза 4: многоэтапное тестирование
- [ ] Юнит-тесты всех модулей
- [ ] Инструментальные Compose-тесты (`MassFlowTest`)
- [ ] Полный набор скриншотов `v190_*.png` (light/dark/1.3x/small/tablet)
- [ ] Устойчивость (авиарежим, process death, поворот, monkey 5000, logcat)
- [ ] Производительность (cold start, gfxinfo, meminfo, APK size vs v1.8.0)
- [ ] Проверки безопасности APK (`aapt2`, grep секретов, manifest flags)

## Фаза 5: независимые ревью
- [ ] 3 read-only субагента (UX/дизайн, архитектура/код, безопасность/ИИ)
- [ ] Проверка и исправление валидных замечаний + повторные тесты

## Фаза 6: финализация (без публикации)
- [ ] Версия `1.9.0 / 10900` (mass flavor)
- [ ] Документация (`04_readiness.md`, `06_developer_guide.md`, `DECISIONS.md`, `09_known_issues.md`, `PRIVACY.md`)
- [ ] Финальная сборка release APK + дымовой прогон на эмуляторе
- [ ] Копирование APK и отчёт `v190_report.md`
- [ ] Коммит, push и финальная передача в plan mode
