# Отчёт о тестировании — TASK-007, 03-testing, round-02

- Роль: tester
- Раунд: 02 (повторное тестирование после устранения DEF-001, цикл REWORK)
- Основание: `DEC-009`, коммит `ff5cddf` (исправление префикса маршрутов + боевой маршрут)
- Дата: 2026-12-03
- Вердикт: **PASS**

## Окружение

| Параметр | Значение |
|---|---|
| JDK | 25.0.3 (release 21) |
| Maven | Wrapper `./mvnw` |
| process-engine | Boot 4.0.4 / Camunda 7.24.0 (standalone-ядро), порт 8082 |
| process-gateway | Boot 4.2.0 / Spring Cloud Gateway WebFlux, порт 8080 |
| БД (test) | in-memory H2 (test-профиль) |
| БД (live) | файловое H2 `jdbc:h2:file:./data/h2/engine` |
| Kafka | `@EmbeddedKafka` только для `ProcessLifecycleEventsIT`; для новых IT не используется |

## Прогнанные команды и результат

| Команда | Результат | Комментарий |
|---|---|---|
| `./mvnw -B verify` (корень) | **BUILD SUCCESS** | Все 5 модулей: process-parent, process-ui, process-gateway, process-model, process-engine (AC-06, NFR-01). Failsafe IT: engine 12, model 34, gateway 2; unit (surefire) — зелёные |
| live: запуск engine (8082) + gateway (8080) из собранных jar | выполнен | см. AC-07; порты свободны до/после, очистка выполнена |

### Сводка по fail-safe/IT (из `target/failsafe-reports`)

| Модуль | IT | Результат |
|---|---|---|
| process-engine | ProcessesApiIT 8, ProcessStartApiIT 3, ProcessLifecycleEventsIT 1 (=12) | 12/12 PASS |
| process-model | TaskApiIT 21, TaskListIT 12, PersistenceIT 1 (=34) | 34/34 PASS (не-регресс) |
| process-gateway | GatewayWebIT 2 | 2/2 PASS |

Unit (surefire): process-engine 43, process-model 29, process-gateway 1 — все PASS (регрессов нет).

## Результаты интеграционных тестов (`ProcessesApiIT`, 8/8 PASS)

| Метод | AC | Результат |
|---|---|---|
| `listProcessesReturns200WithSampleDefinitionFields` | AC-02 | PASS — 200 + массив; 6 полей DTO; `deploymentTime` ISO-8601 UTC `Z` |
| `deployValidBpmnReturns201AndAppearsInList` | AC-04 | PASS — 201 + DTO; определение видно в списке |
| `deployValidBpmnWithExplicitNameUsesIt` | AC-04 | PASS — 201 при явном `name` |
| `deployNonXmlFileReturns400` | AC-05, DEC-007 | PASS — 400 «Некорректный BPMN-файл» |
| `deployInvalidModelBpmnReturns400` | AC-05 | PASS — 400 «Некорректный BPMN-файл» |
| `deployWithoutFileReturns400` | AC-05/AC-03 | PASS — 400 «Не указан файл BPMN» |
| `redeployIdenticalBpmnIsIdempotentSuccess` | DEC-005 | PASS — 201, без новой версии |
| `startProcessNotRegressed` | NFR-05 | PASS — 202/400/404 (не-регресс) |

## Live-проверка AC-07 (e2e через gateway) — после устранения DEF-001

Подняты `process-engine` (8082) и `process-gateway` (8080) из собранных jar.

| Проверка | Ожидание | Факт | Результат |
|---|---|---|---|
| `GET /api/v1/processes` через gateway | 200 + массив | **200** + `[{"processKey":"sampleProcess",...}]` | **PASS** |
| `POST /api/v1/processes` (multipart) через gateway | 201 + DTO | **201** + `{"processKey":"itTestProcess","deploymentId":"4",...}` | **PASS** |
| Контроль: `GET /api/v1/processes` напрямую на движок (8082) | 200 | 200 + `sampleProcess` | OK |
| Контроль: `POST` напрямую на движок (8082) | 201 | 201 (deploymentId 7, version 2) | OK |
| Специфичный маршрут выигрывает у общего | `/api/v1/processes/**` → engine | подтверждено: `/api/v1/processes` возвращает данные движка; `/api/v1/tasks` (общий `/**`) → model (8081, не запущен → 500): разводка сохранена | **PASS** |
| Same-origin / CORS | нет `Access-Control-*` и `@CrossOrigin` | заголовки `Access-Control-*` отсутствуют | OK |

**Вывод по AC-07: PASS.** DEF-001 закрыт: описанные в round-01 первопричины
(неверный property-префикс `spring.cloud.gateway.routes` и отсутствие маршрута
`process-engine-processes` в боевом `gateway-routes.yml`) устранены (`DEC-009`).
Проверено на собранном jar: `process-gateway/target/*.jar` содержит исправленный
`application.yml` с префиксом `spring.cloud.gateway.server.webflux.routes` и
маршрутом `process-engine-processes` (`order: -1`) перед `process-model-api`.

## Перепроверка AC-02 / AC-04 / AC-05 (live через gateway)

| AC | Проверка | Факт | Результат |
|---|---|---|---|
| AC-02 | `GET /api/v1/processes` через gateway | 200 + массив с 6 полями (processKey/name/version/deploymentTime/deploymentId/resourceName) | **PASS** |
| AC-04 | `POST` валидного BPMN через gateway → 201; повторный GET через gateway | 201 (itTestProcess); список содержит `itTestProcess` и `sampleProcess` | **PASS** |
| AC-05 | garbage → 400 «Некорректный BPMN-файл»; без файла → 400 «Не указан файл BPMN»; invalid-model → 400 «Некорректный BPMN-файл» (все через gateway) | 400/400/400 | **PASS** |

## Матрица покрытия критериев приёмки

| AC | Тип проверки | Статус | Комментарий |
|---|---|---|---|
| AC-01 | contract/unit (frontend) + build | **PASS** | Меню слева «Задачи/Процессы», активный пункт; раздел задач без регресса. UI в round-02 не изменялся (коммит — только конфиг gateway); `process-ui` сборка зелёная (root verify) |
| AC-02 | live e2e (gateway) + integration | **PASS** | GET через gateway → 200 + массив с полями; контракт полей подтверждён IT |
| AC-03 | contract/unit (frontend) + build | **PASS** | Кнопка «Добавить процесс» → модал с выбором BPMN + опц. имя; UI не изменялся; сборка зелёная |
| AC-04 | live e2e (gateway) + integration | **PASS** | POST через gateway → 201 + DTO; новое определение видно в списке (повторный GET через gateway) |
| AC-05 | live e2e (gateway) + integration | **PASS** | Ошибки 400 (не-XML / без файла / невалидная модель) через gateway; контракт подтверждён IT |
| AC-06 | e2e (корневой `./mvnw -B verify`) | **PASS** | BUILD SUCCESS; существующие `*IT` engine/model/gateway не регрессируют (engine 12, model 34, gateway 2) |
| AC-07 | e2e (live gateway) | **PASS** | GET/POST `/api/v1/processes` через gateway → 200/201; движок напрямую → то же; специфичный маршрут выигрывает у общего; same-origin без CORS. **DEF-001 закрыт** |

**Покрытие AC: 7/7 подтверждено.**

## Дефекты

- **DEF-001 (blocker, AC-07)** — **закрыт / verified**. Маршрут process-engine через
  gateway активируется (GET/POST через gateway → 200/201). Подробности — `defects.md`.
- **OBS-001 (minor, информационное, не блокирует)** — шумовой стектрейс
  `ProducerStateManager.writeSnapshot` при teardown `@EmbeddedKafka` в
  `ProcessLifecycleEventsIT` по-прежнему появляется в логе, но тест зелёный
  (Tests run: 1, Failures: 0). Не является дефектом AC-06; на контракт не влияет.

## Открытые вопросы

Нет (Q-TEST-01 закрыт решением `DEC-009`). См. `questions-to-manager.md`.

## Вердикт

**PASS.** Все AC-01..AC-07 подтверждены; DEF-001 (бывший blocker) закрыт и
подтверждён live-проверкой; открытых blocker/major нет. Корневая сборка зелёная
(AC-06/NFR-01), существующие `*IT` не регрессируют, контракт `POST .../start` не
сломан. OBS-001 — информационное наблюдение (minor), не блокирует PASS.

## Переход

- Готово к шагу FRONTEND_DEVELOPMENT (при необходимости) → DELIVERY.
- `manifest.json` / `history.md` TASK-007 актуализируются менеджером (вне зоны записи тестировщика).

## Очистка окружения

- Все фоновые процессы (`process-engine` 8082, `process-gateway` 8080) **остановлены**;
  порты 8080/8082 свободны. Посторонние сервисы (8051/8054) не затронуты.
- Временная директория H2 `data/` (live-запуск движка) **удалена**.
- Временные файлы (`/tmp/opencode/t007-*.log`, `garbage.bpmn`, распакованный jar) **удалены**.
- Артефакты `target/` — штатные, в `.gitignore`; новые файлы — только в зоне тестировщика.
