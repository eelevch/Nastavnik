# Руководство разработчика массовой версии «Наставник» (`v1.9.0`)

## 1. Структура модулей и сборок

- **`:core`** — чистый Kotlin без Android-зависимостей: каталог 1 142 российских учебников ФПУ по 27 предметам (`ProgramCatalog`), генераторы математических задач и диагностика ошибок (`TaskBank`, `TaskDiagnoser`), граф тем и адаптивное планирование (`Curriculum`, `Mastery`, `SessionPlanner`).
- **`:gateway`** — опциональный легковесный сервер-шлюз с квотированием по SHA-256 хэшу анонимного токена устройства.
- **`:app`** — Android-приложение на Jetpack Compose с двумя flavor-редакциями (`edition`):
  - `mass` (`app.nastavnik.mass`, `BuildConfig.MASS == true`, версия `1.9.0 / 10900`) — школьная и студенческая массовая редакция;
  - `sirius` (`app.nastavnik`, `BuildConfig.MASS == false`, версия `1.6.0 / 10600`) — отдельная редакция «Сириус» (её файлы `Theme.kt`, `PhoneShell.kt`, `TabletShell.kt`, `HomeScreen.kt` изолированы).

## 2. Навигация массовой версии (`ui/mass/MassNav.kt`, `MassRoot.kt`)

- Вся навигация при `BuildConfig.MASS == true` управляется стеком `MassBackStack` из типизированных маршрутов `MassRoute` (`Home`, `Subject`, `TextbookPicker`, `Coach`, `CoachHistory`, `Practice`, `Map`, `Lab`, `Profile`, `Settings`, `Notebook`, `Review`, `CleanHistory`, `Clean`, `CleanTest`).
- Стек сериализуется в `Bundle` (`KEY_MASS_STACK`) через `MassRoute.encode()` / `decode()`, поэтому переживает поворот экрана и выгрузку процесса системой.
- Чтобы добавить новый экран массовой версии:
  1. Добавьте подтип `MassRoute` и его кодирование/декодирование в `MassNav.kt` + тест в `MassNavTest.kt`.
  2. Добавьте ветку `when (route)` в `MassRoot.kt`.

## 3. Дизайн-система «Тихая полка» (`ui/mass/MassTokens.kt`, `MassKit.kt`)

- Цветовые токены светлой и тёмной тем заданы в `MassTokens.kt` и проверяются на контраст WCAG 2.1 AA (`≥ 4.5:1`) автотестом `MassTokensContrastTest.kt`.
- Все экраны массовой версии рендерятся внутри `MassTheme` и используют компоненты `MassScaffold`, `MassTopBar`, `MassBottomBar` (с аппаратным размытием `BlurEffect` `36.dp`), `MassCard`, `MassListRow`, `MassButton`, `MassIconButton`, `MassChip`, `MassSectionHeader`, `MassSheet`, `MassDialog`, `MassTextField`, `MassEmptyState`, `MassErrorBox`, `MassSkeleton`.

## 4. ИИ-конвейер и детская безопасность

- `ai/GigaChatClient.kt` — клиент Сбер GigaChat: автоматическое обновление OAuth-токена при `401`, маршрутизация текстовых запросов в `GigaChat-2`, а запросов с изображениями — в `GigaChat-2-Pro` (с резервом `GigaChat-2-Max`), автоматическое удаление временных изображений `POST /files/{id}/delete` сразу после ответа.
- `ai/Prompts.kt` и `learn/CoachPrompt.kt` — системные правила `CHILD_SAFETY` и педагогический промпт по выбранному учебнику и текущей главе без выдачи готового ответа для списывания. При разборе по фото первая строка `УСЛОВИЕ:` сохраняется в истории диалога Room (`subject = "coach:<subjectId>"`), чтобы наставник помнил задачу на следующих шагах без повторной отправки картинки.

## 5. Сборка, тесты и репозитории

```bash
# Прогон всех JVM-тестов обеих редакций и ядра
./gradlew :core:test :gateway:test :app:testMassDebugUnitTest :app:testSiriusDebugUnitTest

# Сборка релизного APK массовой версии
./gradlew :app:assembleMassRelease
```

- Закрытый репозиторий массовой версии: `https://github.com/eelevch/Nastavnik-Mass` (remote `mass`).
- Публичный репозиторий для автообновления установленных клиентов (`nastavnik-mass.apk` в GitHub Releases): `https://github.com/eelevch/Nastavnik` (remote `origin`, ветка `feature/mass-overhaul`).
