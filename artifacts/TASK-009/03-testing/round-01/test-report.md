# Test Report: TASK-009, 03-testing, round-01 (backend process-engine)

- Роль: tester
- Шаг: TESTING, round-01
- Раунд: round-01
- Дата: 2026-12-06
- Вердикт: **PASS**

## Окружение

| Параметр | Значение |
|---|---|
| Java | 25.0.3 |
| Maven | Maven Wrapper `./mvnw` |
| Spring Boot | 3.x (Boot 4.x API, `tools.jackson`) |
| БД интеграционных тестов | in-memory H2 `jdbc:h2:mem:engine-test-${random.uuid}` (профиль `test`) |
| Клиент IT | JDK `HttpClient` + `@LocalServerPort` (Boot 4.x — `TestRestTemplate` нет) |
| Failsafe/Surefire | в корневом `pom.xml`; `*IT.java` → failsafe (`integration-test`/`verify`) |
| Запуск | из корня проекта `./mvnw -B verify` |

## Команды

| Команда | Результат |
|---|---|
| `./mvnw -B -pl process-engine -am verify` | `BUILD SUCCESS` |
| `./mvnw -B verify` (полный, из корня; NFR-01/AC-06) | `BUILD SUCCESS` |
| `git diff --stat` по `process-gateway/`, `pom.xml`, `process-engine/pom.xml` | пусто — не изменены (NFR-05) |

## Результаты по новому IT `ProcessBpmnAndDeleteApiIT` (11 тестов)

`Tests run: 11, Failures: 0, Errors: 0, Skipped: 0`

| Тест | Результат | AC |
|---|---|---|
| `getBpmnValidKeyReturns200WithProcessBpmnDto` | ✅ | AC-03 |
| `getBpmnReturnsLatestVersionAfterRedeploy` | ✅ | AC-03 |
| `getBpmnNonexistentKeyReturns404` | ✅ | AC-05 |
| `getBpmnBlankKeyReturns400` | ✅ | AC-05 |
| `deleteValidKeyReturns204AndRemovesProcessCascade` | ✅ | AC-04 |
| `deleteRemovesAllVersions` | ✅ | AC-04 |
| `deleteAlreadyDeletedKeyReturns404` | ✅ | AC-04 |
| `deleteNonexistentKeyReturns404` | ✅ | AC-05 |
| `deleteBlankKeyReturns400` | ✅ | AC-05 |
| `deployProcessNotRegressed` | ✅ | AC-06/NFR-05 |
| `startProcessNotRegressed` | ✅ | AC-06/NFR-05 |

## Сводка по модулям (полный `./mvnw -B verify`)

| Модуль | Статус сборки | Итог тестов |
|---|---|---|
| process-parent | SUCCESS | — |
| process-ui | SUCCESS | — |
| process-gateway | SUCCESS | 2 (`GatewayWebIT`) |
| process-model | SUCCESS | 54 |
| process-engine | SUCCESS | 66 unit + 26 `*IT` (в т.ч. новый 11) |

Общее: `BUILD SUCCESS` (выход 0). Существующие `*IT` `process-engine`
(`ProcessesApiIT` 8, `ProcessStartApiIT` 3, `ProcessLifecycleEventsIT` 1,
`ProcessStartWithTaskIdIT` 3) и `process-model`/`process-gateway` — без регресса.

## Матрица покрытия критериев

| AC | Статус | Доказательство |
|---|---|---|
| AC-03 (получение BPMN последней версии; 200) | ✅ | `getBpmnValidKeyReturns200WithProcessBpmnDto`, `getBpmnReturnsLatestVersionAfterRedeploy` |
| AC-04 (каскадное удаление, 204, список пуст, повторный → 404) | ✅ | `deleteValidKeyReturns204AndRemovesProcessCascade`, `deleteRemovesAllVersions`, `deleteAlreadyDeletedKeyReturns404` |
| AC-05 (ошибки 400/404/500 не маскируются; действие не молчит) | ✅ (частично) | `getBpmnNonexistentKeyReturns404`, `getBpmnBlankKeyReturns400`, `deleteNonexistentKeyReturns404`, `deleteBlankKeyReturns400`; каналы 400/404 подтверждены, ветка 500 — см. «Не проверено» |
| AC-06 (`./mvnw -B verify` BUILD SUCCESS; существующие `*IT` без регресса; `start`/`deploy` не сломаны) | ✅ | полный `./mvnw -B verify` → BUILD SUCCESS; `deployProcessNotRegressed`, `startProcessNotRegressed`; все модули зелёные |
| AC-07 (эндпоинты через gateway; same-origin без CORS) | ✅ (инспекция + сборка) | маршрут `Path=/api/v1/processes/**` → 8082 сохраняется (конфиг не менялся); модуль `process-gateway` собирается, `GatewayWebIT` без регресса; CORS/`@CrossOrigin` не добавлено (grep) |
| AC-01/02/08 (UI: моделлер, версия/список, сборка bpmn-io) | — (не в этом раунде) | UI-скоуп — шаг FRONTEND_DEVELOPMENT. Модуль `process-ui` в сборке SUCCESS, но это Java-часть модуля, не `npm build` |

Покрытие в этом раунде (backend) — по AC, затрагивающим `process-engine`:
**AC-03, AC-04, AC-05, AC-06 — подтверждены; AC-07 — подтверждён инспекцией +
сборкой; AC-01/AC-02/AC-08 — UI/фронт, вне скоупа backend-раунда** (см. Q-TEST-01).

## Не проверено / ограничения

1. **Ветка `500`** для новых эндпоинтов (design.md §4.1/§4.2) не воспроизводится
   интеграционно без искусственного сбоя движка (повреждение БД/конфигурации).
   Контракт «не маскировать» проверен с противоположной стороны: невалидный/пустой
   ключ → 400, отсутствие объекта → 404 (не 500), а в обработчике
   `GlobalExceptionHandler` `ProcessEngineException`/`IllegalStateException` не
   переводятся в 4xx (generic → 500, фиксированное сообщение). Открытых дефектов
   маскировки не выявлено.
2. **AC-07 сквозным IT не проверен** — тест ходит на движок напрямую; в
   `process-gateway` нет IT на маршруты `/processes/**`. Подтверждение — инспекция
   маршрута и сборка модуля gateway (см. Q-TEST-01).
3. **Рабочее дерево git** содержит незакоммиченные изменения, не относящиеся к
   backend-скоупу TASK-009 (идут от прошлых раундов TASK-008: `process-model/
   TaskEventService.java`, `SampleAutoCompleteDelegate`, `SetTaskStatusDelegate`,
   `sample-process.bpmn`, `.opencode/**`, `AGENTS.md`). Для TASK-009 релевантные
   зоны (`process-engine`, `artifacts/TASK-009/**`) — в порядке; `process-gateway`,
   корневой/`process-engine` `pom.xml` — без изменений. Требует подтверждения
   менеджера о чистоте коммитов перед сдачей (см. Q-TEST-02).

## Дефекты

Открытых дефектов `blocker`/`major` — **нет** (подробно — `defects.md`).

## Вердикт

**PASS.** Все backend-критерии (AC-03/AC-04/AC-05/AC-06) подтверждены
интеграционными тестами; не-регресс NFR-05 (существующий `POST .../start` и
`POST /processes`) подтверждён; полная сборка `./mvnw -B verify` → BUILD SUCCESS.
Открытых `blocker`/`major` дефектов нет. UI-скоуп (AC-01/02/08) вынесен в
отдельный шаг FRONTEND_DEVELOPMENT и в данном backend-раунде не оценивается.
