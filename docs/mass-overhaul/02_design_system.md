# Дизайн-система массовой редакции v2 — «Тихая полка»

## Идея и визуальное направление
- Спокойный «бумажный» интерфейс: обложки настоящих школьных учебников — единственный громкий цветовой акцент на экране.
- Один чернильно-синий системный акцент; никаких Duolingo-цветов и 3D-кнопок `Chunky*`.
- Типографическая иерархия на шрифте **Onest** (`regular`, `medium`, `semibold`, `bold`). Использование `FontWeight.ExtraBold` в mass-коде запрещено.
- Не более одного главного действия (Primary) на экране.
- Цвета предметов из `SubjectStyle` допускаются только как точка 8–10 dp, оттенок иконки 20 dp и фон генерируемой обложки.

## Семантические токены (`MassTokens`)

### Светлая тема (Light)
- `bg`: `#FFF7F6F3`
- `surface`: `#FFFFFFFF`
- `surfaceAlt`: `#FFF0EEEA`
- `line`: `#FFE6E3DD`
- `lineStrong`: `#FFD2CEC6`
- `ink`: `#FF1B1D21`
- `inkSoft`: `#FF565B63`
- `inkMuted`: `#FF62676E` *(скорректирован с `#6E737A` до `#62676E` с сохранением холодного оттенка ради WCAG AA ≥ 4.5:1 на `bg` = 5.32:1 и `surfaceAlt` = 4.95:1)*
- `accent`: `#FF3346D3`
- `onAccent`: `#FFFFFFFF`
- `accentSoft`: `#FFECEEFD`
- `accentText`: `#FF2B3BB5`
- `success`: `#FF17784B`
- `successSoft`: `#FFE4F3EB`
- `warning`: `#FF9A5A00`
- `warningSoft`: `#FFFFF1DB`
- `danger`: `#FFC2372E`
- `dangerSoft`: `#FFFCEBE9`
- `focus`: `#FF3346D3`

### Тёмная тема (Dark)
- `bg`: `#FF121316`
- `surface`: `#FF1B1D21`
- `surfaceAlt`: `#FF24262B`
- `line`: `#FF30333A`
- `lineStrong`: `#FF3D4048`
- `ink`: `#FFECEDEF`
- `inkSoft`: `#FFB0B4BB`
- `inkMuted`: `#FF969AA2`
- `accent`: `#FF8E9CFF`
- `onAccent`: `#FF10121A`
- `accentSoft`: `#FF23284A`
- `accentText`: `#FFA9B4FF`
- `success`: `#FF5CC48D`
- `successSoft`: `#FF17301F`
- `warning`: `#FFF0B357`
- `warningSoft`: `#FF33270F`
- `danger`: `#FFFF8A80`
- `dangerSoft`: `#FF3A1D1B`
- `focus`: `#FF8E9CFF`

Все пары текст/фон проверяются автотестом `MassTokensContrastTest` по WCAG AA (≥ 4.5:1). При необходимости корректировки оттенка обновления фиксируются в этом файле.

## Типографика (Onest)

| Стиль | Размер / интерлиньяж | Начертание |
|---|---|---|
| `displaySmall` | 30 / 36 sp | Bold |
| `titleLarge` | 22 / 28 sp | SemiBold |
| `titleMedium` | 17 / 24 sp | SemiBold |
| `bodyLarge` | 16 / 24 sp | Regular |
| `bodyMedium` | 15 / 22 sp | Regular |
| `bodySmall` | 13 / 18 sp | Regular |
| `labelLarge` | 15 / 20 sp | SemiBold |
| `labelMedium` | 13 / 18 sp | Medium |

## Компоненты и отступы
- Шкала отступов: `4 / 8 / 12 / 16 / 24 / 32 dp`, поля экрана `20 dp`.
- На ширине ≥ `600 dp` контент центрируется с `maxWidth = 720 dp` (кроме сетки обложек с адаптивными колонками: мин. плитка `104 dp` на телефоне, `132 dp` на планшете).
- Все интерактивные элементы имеют ripple, корректную семантику (`Role`, `selectable`/`toggleable`), и размер зоны нажатия ≥ `48 dp`.
- Компоненты: `MassTheme`, `MassButton` (`Primary | Secondary | Text | Danger`, `Large 52dp | Medium 44dp`), `MassCard`, `MassListRow`, `MassTopBar`, `MassBottomBar`, `MassChip`, `MassSectionHeader`, `MassEmptyState`, `MassErrorBox`, `MassSkeleton`, `MassSheet`, `MassDialog`, `MassTextField`.
