# Test Plan: TASK-009, 03-testing, round-02 (повторное тестирование после DELIVERY_REWORK — фикс «Редактировать», DEC-012)

- Роль: tester
- Шаг: TESTING, round-02
- Причина раунда: **DELIVERY_REWORK (DEC-012)** — дефект пользователя «при редактировании — не удалось загрузить схему процесса». Исправление frontend round-03: в `process-ui/frontend` добавлен **`camunda-bpmn-moddle@7.0.1`** (descriptor-only `resources/camunda.json`, 4 kB) и зарегистрирован в ядровом `bpmn-js/lib/Modeler` через `moddleExtensions: { camunda: camundaModdle }`. После фикса — повторный полный цикл: REVIEW (round-03, APPROVED) → TESTING (этот round-02) → DELIVERY.
- Скоуп: **полная сквозная сборка** всех модулей + подтверждение не-регресса backend-контрактов `process-engine` (уже проверены в round-01, перепроверяются в полной сборке) + проверка зон NFR-05 + косвенное подтверждение фикса «Редактировать» (AC-03/AC-01/AC-02/AC-08).
- Дата: 2026-12-06

## Окружение

| Параметр | Значение |
|---|---|
| Java | 25.0.3 |
| Maven | Maven Wrapper `./mvnw` (из корня) |
| Spring Boot | 3.x (Boot 4.x API, `tools.jackson`) |
| БД интеграционных тестов | in-memory H2 `jdbc:h2:mem:...` (профиль `test`) |
| Клиент IT | JDK `HttpClient` + `@LocalServerPort` |
| Failsafe/Surefire | настроены в корневом `pom.xml` (`*IT.java` → failsafe, `*Test.java` → surefire); `*IT`-запуск только через `verify`. Тестировщик `pom.xml` не правит |
| Запуск | из корня проекта `./mvnw -B verify` (NFR-01/AC-06) |
| Frontend smoke | `bpmn-moddle` + `resources/camunda.json` (transitive), скрипт в `process-ui/frontend`, Node v18 |

## Матрица покрытия AC → тест/проверка → тип → что проверяем

| AC | Проверка | Тип | Что проверяем |
|---|---|---|---|
| AC-06 / NFR-01 | `./mvnw -B verify` (полная сборка из корня) | build | **BUILD SUCCESS**; суммарно unit + IT по модулям (process-ui, process-gateway, process-model, process-engine); существующие `*IT` — без регресса |
| AC-03 (не-регресс) | `ProcessBpmnAndDeleteApiIT` (`getBpmnValidKeyReturns200...`, `getBpmnReturnsLatestVersionAfterRedeploy`) | integration | `GET /api/v1/processes/{key}/bpmn` → 200 + `ProcessBpmnDto`; возврат последней версии после редеплоя. Ожидаемо зелёные в полной сборке |
| AC-04 (не-регресс) | `ProcessBpmnAndDeleteApiIT` (`deleteValidKeyReturns204...`, `deleteRemovesAllVersions`, `deleteAlreadyDeletedKeyReturns404`) | integration | `DELETE /api/v1/processes/{key}` → 204 (каскад, все версии, инстансы/история), повторный → 404 |
| AC-05 (не-регресс) | `ProcessBpmnAndDeleteApiIT` (`getBpmnNonexistent...`, `getBpmnBlank...`, `deleteNonexistent...`, `deleteBlank...`) | integration | 400/404 для клиентских ошибок (не 500) |
| AC-06 / NFR-05 (не-регресс) | `deployProcessNotRegressed`, `startProcessNotRegressed` (`ProcessBpmnAndDeleteApiIT`) + `ProcessStartApiIT` + `ProcessesApiIT` | integration | `POST /api/v1/processes` (201/400), `POST /processes/{key}/start` (202/400/404) — не сломаны |
| NFR-05 | `git diff --name-only` + `git status --short` | review | изменения локализованы: `process-gateway`, `process-model` (в части TASK-009), корневой/модульные `pom.xml` — **не изменены**; правки TASK-009 — в `process-engine/**` и `process-ui/frontend/**` + `artifacts/TASK-009/**`, `.gitignore` |
| AC-08 / NFR-02 (фикс bpmn-io) | `grep -E '(@bpmn-io/properties-panel|camunda-bpmn-js|"properties-panel")' package-lock.json` → 0 совпадений; `resolved`-URLы — внутренний Nexus; `package.json` → `bpmn-js 13.2.2` + `camunda-bpmn-moddle 7.0.1` | review | только bpmn-io (NFR-02/ADR-004); свойства-панель и `camunda-bpmn-js` **не** добавлены |
| AC-03/AC-01/AC-02 (фикс «Редактировать», косвенно) | Smoke: `bpmn-moddle` + `resources/camunda.json` парсит `sample-process.bpmn` (содержит `camunda:historyTimeToLive`, `camunda:executionListener`) | smoke | `warnings=0`, `process id=sampleProcess`, Camunda-атрибуты читаются → `importXML` на «Редактировать» проходит (дефект DEC-012 снят); `camunda-bpmn-moddle` + `bpmn-js` присуствуют, `moddleExtensions` зарегистрирован (`ProcessEditorModal.tsx:3,61`) |
| NFR-01 (process-ui) | `./mvnw -B verify` — модуль `process-ui` | build | `process-ui` собирается (внутри: `npm ci` → tsc → vite build), зелёный |

## Что в этом раунде НЕ делается (и почему)

- **Новых `*IT` не создаю**: backend `process-engine` фикс не менял (изменения только в `process-ui/frontend`), существующие `*IT` уже покрывают контракты (round-01, PASS). Задача раунда — сквозная сборка + подтверждение не-регресса и корректности фикса.
- **`process-gateway`, `process-model`, `pom.xml` не меняются** (зоны NFR-05; фикс — только frontend).
- **Ручной браузерный сценарий** создания/редактирования/удаления (AC-01/02/03/04 UI) — вне возможностей integration-теста (React/Vite SPA); подтверждается косвенно (сборка + smoke-парсинг) и остаётся ограничением раунда (см. «Ограничения»).
- Ветка `500` backend-эндпоинтов не воспроизводится интеграционно без искусственного сбоя движка (анализ `GlobalExceptionHandler` подтверждён в round-01).
