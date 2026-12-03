# Отчёт о тестировании — TASK-007, 03-testing, round-01

- Роль: tester
- Раунд: 01
- Модули: `process-engine` (новые эндпоинты), `process-gateway` (маршрут), `process-ui` (меню/раздел)
- Дата: 2026-12-03
- Вердикт: **FAIL** (открытый blocker DEF-001)

## Окружение

| Параметр | Значение |
|---|---|
| JDK | 25.0.3 (release 21) |
| Maven | Wrapper `./mvnw` |
| process-engine | Boot 4.0.4 / Camunda 7.24.0 (standalone-ядро) |
| process-gateway | Boot 4.2.0 / Spring Cloud Gateway WebFlux |
| БД (тест) | in-memory H2 `jdbc:h2:mem:*` (test-профиль, конвенция TASK-003) |
| БД (live) | файловое H2 `jdbc:h2:file:./data/h2/engine` |
| Kafka | `@EmbeddedKafka` для `ProcessLifecycleEventsIT`; для новых IT не используется |

## Прогнанные команды и результат

| Команда | Результат | Комментарий |
|---|---|---|
| `./mvnw -B -pl process-engine verify` | **BUILD SUCCESS** | unit 42/42; IT 12/12 (ProcessesApiIT 8, ProcessStartApiIT 3, ProcessLifecycleEventsIT 1) |
| `./mvnw -B verify` (корень) | **BUILD SUCCESS** | Все 5 модулей: process-parent, process-ui, process-gateway, process-model, process-engine (AC-06, NFR-01) |
| `./mvnw -B -pl process-engine,process-gateway -am package -DskipTests` | BUILD SUCCESS | Сборка jar для live-проверки AC-07 |
| live: запуск engine (8082) + gateway (8080) | выполнен | см. AC-07 |

## Результаты интеграционных тестов (`ProcessesApiIT`, 8/8 PASS)

| Метод | AC | Результат |
|---|---|---|
| `listProcessesReturns200WithSampleDefinitionFields` | AC-02 | PASS — 200 + массив; у `sampleProcess` 6 полей DTO; `deploymentTime` ISO-8601 UTC `Z`; `resourceName=bpmn/sample-process.bpmn` |
| `deployValidBpmnReturns201AndAppearsInList` | AC-04 | PASS — POST multipart → 201 + DTO; определение видно в списке (тот же deploymentId) |
| `deployValidBpmnWithExplicitNameUsesIt` | AC-04 | PASS — 201 + DTO (processKey `itTestProcess`) при явном `name` |
| `deployNonXmlFileReturns400` | AC-05, DEC-007 | PASS — 400; message «Некорректный BPMN-файл» (SAXParseException-причина) |
| `deployInvalidModelBpmnReturns400` | AC-05 | PASS — 400; message «Некорректный BPMN-файл» (ParseException) |
| `deployWithoutFileReturns400` | AC-05/AC-03 | PASS — 400; message «Не указан файл BPMN» (MissingServletRequestPart) |
| `redeployIdenticalBpmnIsIdempotentSuccess` | DEC-005 | PASS — повторный деплой идентичного BPMN → 201, без новой версии (тот же version/deploymentId) |
| `startProcessNotRegressed` | NFR-05 | PASS — POST `.../start`: existing → 202, blank → 400, nonexistent → 404 (не-регресс) |

## Live-проверка AC-07 (e2e через gateway)

Подняты `process-engine` (8082) и `process-gateway` (8080) из собранных jar.

| Проверка | Ожидание | Факт | Результат |
|---|---|---|---|
| `GET /api/v1/processes` через gateway | 200 + массив | **404** (`path=/api/v1/processes`, Not Found) | **FAIL** (DEF-001) |
| `POST /api/v1/processes` (multipart) через gateway | 201 + DTO | **404** | **FAIL** (DEF-001) |
| Контроль: `GET /api/v1/processes` напрямую на движок (8082) | 200 + массив | 200 + `sampleProcess` | OK |
| Переопределение конфига gateway на актуальный префикс `...server.webflux.routes` | 200 / 201 | GET → **200**, POST → **201** (`itTestProcess`, deploymentId=101) | OK — первопричина подтверждена |
| Same-origin / CORS | нет `Access-Control-*` заголовков и `@CrossOrigin` | не добавлены | OK |

**Вывод по AC-07: FAIL** — маршрут к движку через gateway не активируется
(DEF-001, блокер). При исправлении префикса (вариант A в Q-TEST-01) и добавлении
маршрута в боевой `gateway-routes.yml` — работает (подтверждено live-переопределением).

## Матрица покрытия критериев приёмки

| AC | Тип проверки | Статус | Комментарий |
|---|---|---|---|
| AC-01 | contract/unit (frontend) + build | **PASS** | Меню слева «Задачи/Процессы», активный пункт; выбор «Задачи» → существующий список задач без регресса (компоненты задач не изменены, ADR-004/005). `npm run build`/`tsc` в process-ui — зелёные (frontend self-check) |
| AC-02 | integration (+ e2e) | **FAIL (блокируется DEF-001)** | Backend-эндпоинт подтверждён IT (`listProcessesReturns200WithSampleDefinitionFields`); доступ через gateway (требование AC-02/AC-07) — **404** |
| AC-03 | contract/unit (frontend) + build | **PASS** | Кнопка «Добавить процесс» → модал с `input type=file accept=".bpmn,.bpmn20.xml"` + опц. имя (ProcessCreateModal.tsx) |
| AC-04 | integration (+ e2e) | **FAIL (блокируется DEF-001)** | Backend-деплой подтверждён IT (201, виден в списке); деплой через gateway — **404** |
| AC-05 | integration | **PARTIAL / FAIL (end-to-end блокируется DEF-001)** | Backend-ошибки 400 подтверждены IT (не-XML, невалидная модель, без файла); отображение обращений через gateway не проверяется из-за 404 |
| AC-06 | e2e (корневой `./mvnw -B verify`) | **PASS** | BUILD SUCCESS; существующие `*IT` engine/model не регрессируют (ProcessStartApiIT 3/3, ProcessLifecycleEventsIT 1/1) |
| AC-07 | e2e (live gateway) | **FAIL** | GET/POST `/api/v1/processes` через gateway → **404** (DEF-001, blocker) |

**Покрытие AC: подтверждено полностью — AC-01, AC-03, AC-06 (3/7).**
**Подтверждено на backend-уровне (IT), но не end-to-end из-за DEF-001 — AC-02, AC-04, AC-05.**
**Не выполнено — AC-07 (defect DEF-001).**

> Замечание: AC-02/AC-04/AC-05 — UI-критерии; их backend-составляющая подтверждена
> IT (движок отвечает 200/201/400), а доступ через gateway (требование AC-07 и
> NFR-03) падает из-за DEF-001. Поэтому формально эти UI-AC не закрыты end-to-end.

## Дефекты

- **DEF-001 (blocker, AC-07)** — маршрут gateway к движку не активируется: неверный
  property-префикс в `application.yml` + отсутствие маршрута в боевом
  `gateway-routes.yml`. Подробности — `defects.md`.
- Наблюдение OBS-001 (minor, не блокирует): стектрейс `ProducerStateManager.writeSnapshot`
  при teardown `@EmbeddedKafka` в `ProcessLifecycleEventsIT`; тест зелёный.

## Вердикт

**FAIL.** Открытый blocker DEF-001 подтверждён live-проверкой AC-07 (GET/POST через
gateway → 404). Пока DEF-001 открыт, раунд не может быть PASS. Backend-эндпоинты
движка корректны (IT 8/8), существующий `POST .../start` не сломан, корневая сборка
зелёная (AC-06). Требуется доработка конфигурации gateway (вариант A, Q-TEST-01)
с последующей перепроверкой.

## Переход

- Повторная проверка после доработки: `./mvnw -B verify` + live-сценарий AC-07.
- `manifest.json` / `history.md` TASK-007 актуализируются менеджером (вне зоны записи тестировщика).

## Очистка окружения

- Все фоновые java-процессы (`process-engine` 8082, `process-gateway` 8080) **остановлены**.
- Временная директория H2 `data/` (создана live-запуском движка) **удалена**.
- Временные файлы и логи (`/tmp/opencode/*.log`, `gw-fix-test.yml`, `*.json`) **удалены**.
- Артефакты сборки `target/` — штатные, в `.gitignore`; новые файлы в репозитории —
  только в зоне тестировщика (`ProcessesApiIT.java`, `src/test/resources/it/`, `03-testing/`).
