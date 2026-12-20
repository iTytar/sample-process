# Test Plan: TASK-009, 03-testing, round-01 (backend process-engine)

- Роль: tester
- Шаг: TESTING, round-01
- Скоуп: новые backend-эндпоинты `process-engine` (design.md §4.1/§4.2, ADR-002/003,
  DEC-003/004/005) + не-регресс существующих контрактов (NFR-05, AC-06).
  UI-скоуп (bpmn-io, `process-ui/frontend`) — шаг FRONTEND_DEVELOPMENT, не в этом раунде.
- Даты: 2026-12-06

## Окружение

- Java 25.0.3, Maven Wrapper (`./mvnw`), Spring Boot 3.x (Boot 4.x API — `tools.jackson`).
- Проброс тестов: чисто из корня проекта `./mvnw -B verify` (NFR-01/AC-06).
- Сборка модуля: `./mvnw -B -pl process-engine -am verify`.
- Тестовый профиль: `@ActiveProfiles("test")` + in-memory H2
  `jdbc:h2:mem:engine-test-${random.uuid};DB_CLOSE_DELAY=-1` (process-engine).
- Failsafe/surefire настроены в корневом `pom.xml` (`*IT.java` → failsafe,
  `*Test.java` → surefire) — тестировщик не правит (наличие подтверждено).

## Матрица покрытия AC → тест → тип → что проверяем

| AC | Тест | Тип | Что проверяем |
|---|---|---|---|
| AC-03 | `getBpmnValidKeyReturns200WithProcessBpmnDto` | integration | `GET .../{key}/bpmn` валидного деплоенного ключа → 200; `ProcessBpmnDto` (processKey/version/deploymentId/resourceName); `bpmnXml` непустой, содержит BPMN-namespace и `<process id="{key}">` |
| AC-03 | `getBpmnReturnsLatestVersionAfterRedeploy` | integration | после повторного деплоя **изменённого** BPMN того же ключа → `version` инкрементирован (v2 = v1+1), `bpmnXml` соответствует новой версии (содержит `markerEvent`) — DEC-003 «текущая (последняя) версия» |
| AC-05 | `getBpmnNonexistentKeyReturns404` | integration | несуществующий/незадеплоенный ключ → 404 `ApiError` (status 404, message «Процесс не найден: {key}»), не 500 |
| AC-05 | `getBpmnBlankKeyReturns400` | integration | пустой/blank (URL-encoded `%20`) ключ → 400 (невалидный ключ → 4xx, не 5xx) |
| AC-04 | `deleteValidKeyReturns204AndRemovesProcessCascade` | integration | валидный ключ → 204 (тело пустое); после — ключ исчез из `GET /processes`, `GET .../bpmn` → 404; история (`HistoryService`) и runtime-инстансы (`RuntimeService`) по ключу = 0 (каскад, ADR-003/DEC-004) |
| AC-04 | `deleteRemovesAllVersions` | integration | каскадное удаление **всех** версий (два деплоя того же ключа) → после 204 ключа нет в списке (старых версий не осталось) |
| AC-04 | `deleteAlreadyDeletedKeyReturns404` | integration | повторный DELETE удалённого ключа → 404 (понятная ошибка «уже удалено»), не 500 |
| AC-05 | `deleteNonexistentKeyReturns404` | integration | удаление несуществующего ключа → 404 |
| AC-05 | `deleteBlankKeyReturns400` | integration | пустой/blank ключ → 400, не 500 |
| AC-06 / NFR-05 | `deployProcessNotRegressed` | integration | существующий `POST /api/v1/processes` (multipart) → 201 (валидный BPMN), 400 (без файла) — не сломан |
| AC-06 / NFR-05 | `startProcessNotRegressed` | integration | существующий `POST .../{key}/start` → 202 (существующий), 400 (blank), 404 (несуществующий) — не сломан, пути разные от новых эндпоинтов |
| AC-06 / NFR-01 | `./mvnw -B verify` (полная сборка из корня) | build | BUILD SUCCESS; `process-model`, `process-gateway`, `process-engine` существующие `*IT` — без регресса |
| AC-07 | проверка через инспекцию/сборку | review | маршрут gateway `Path=/api/v1/processes/**` → 8082 уже покрывает `GET .../{key}/bpmn` и `DELETE .../{key}`; конфиг `process-gateway` не менялся; модуль `process-gateway` собирается, `GatewayWebIT` без регресса |
| NFR-05 | `git diff`/`git status` | review | изменения локализованы: `process-gateway`, корневой/`process-engine` `pom.xml` — без изменений |

## Отмечено в плане (не блокирует)

- `500` для новых эндпоинтов согласно design.md §4.1/§4.2 допустим только при
  искусственном сбое движка; контракт «не маскировать» (400/404 = запрос клиента,
  500 = сбой движка) проверяется на ветках 400/404, отсутствие глухого перевода
  `ProcessEngineException` в 4xx подтверждается кодом `GlobalExceptionHandler` +
  `ProcessService` (детали в test-report, раздел «не проверено»).
- Сквозная проверка AC-07 «через gateway» по-настоящему не выполняется IT-тестом
  process-engine (тест ходит на движок напрямую); в процессе-gateway отсутствует
  IT на маршруты `/processes/**`. Подтверждение — инспекция маршрута + сборка
  модуля gateway (см. вопросы Q-TEST-01).
