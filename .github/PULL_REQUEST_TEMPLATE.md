## Что сделано
- Краткий список изменений и затронутых модулей (`:app`, `:core`, `:gateway`).

## Чеклист проверки
- [ ] `./gradlew :core:test :gateway:test :gateway:installDist :app:testSiriusDebugUnitTest :app:testMassDebugUnitTest`
- [ ] `./gradlew assembleRelease` (без ошибок `lintVital`)
- [ ] Нет утечек секретов, ключей, токенов или новых `keystore`
- [ ] Архитектурные решения зафиксированы в `DECISIONS.md`
