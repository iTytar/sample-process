# План тестирования — TASK-007, round-01 (TESTING)

- Роль: tester
- Раунд: 01
- Модули: `process-engine`, `process-gateway`, `process-ui` (+ регресс `process-model`)
- Дата: 2026-12-03
- Основание: `01-architecture/design.md` (§4.1/§4.2, §6, §7.1, §9, §11, §14),
  `01-architecture/adr/ADR-001/002/003`, `00-intake/requirements.md` (AC-01..07),
  `00-intake/decisions.md` (DEC-003/005/007/008), `02-development/round-01/changes.md`,
  `02-frontend/round-01/changes.md`

## Цель раунда

1. Написать интеграционные тесты `process-engine` для новых эндпоинтов
   `GET /api/v1/processes` и `POST /api/v1/processes` (деплой BPMN multipart)
   и подтвердить, что существующий `POST /api/v1/processes/{processKey}/start`
   не сломан (регресс).
2. Прогнать корневой `./mvnw -B verify` (NFR-01, AC-06).
3. Проверить вывод движка через gateway (AC-07) — GET/POST через gateway,
   включая риск multipart-форвардинга (design §14).

## Матрица «Критерий приёмки → тест → тип → что проверяем»

| AC | Тест (файл) / проверка | Тип | Что проверяем | Ожидание |
|---|---|---|---|---|
| AC-01 | разбор `App.tsx`/`Sidebar.tsx`, `types/process.ts` (frontend round-01) + `npm run build`/`tsc` | unit/contract (frontend) | Меню слева «Задачи/Процессы», активный пункт; выбор «Задачи» → существующий список задач без регресса | PASS |
| AC-02 | `ProcessesApiIT.listProcessesReturns200WithSampleDefinitionFields` | integration | `GET /api/v1/processes` → 200, массив; поля processKey/name/version/deploymentTime/deploymentId/resourceName; автодеплой sampleProcess | 200 + корректные поля |
| AC-02 (e2e) | live-проверка через gateway (AC-07) | e2e | Список определений доходит до движка через gateway | ожидалось 200; **фактически 404** (см. DEF-001) |
| AC-03 | разбор `ProcessCreateModal.tsx`, `ProcessListView.tsx` + `npm run build` | contract/unit (frontend) | Кнопка «Добавить процесс» → модал с `input type=file accept=".bpmn,.bpmn20.xml"` + опц. имя | PASS |
| AC-04 | `ProcessesApiIT.deployValidBpmnReturns201AndAppearsInList`, `deployValidBpmnWithExplicitNameUsesIt` | integration | `POST /api/v1/processes` (multipart file+name) → 201 + DTO; определение видно в списке | 201 + виден в списке |
| AC-04 (e2e) | live-проверка через gateway | e2e | Деплой BPMN доходит до движка через gateway (multipart-форвардинг) | ожидалось 201; **фактически 404** (см. DEF-001) |
| AC-05 | `deployNonXmlFileReturns400`, `deployInvalidModelBpmnReturns400`, `deployWithoutFileReturns400` | integration | Невалидный/повреждённый BPMN → 400 + сообщение; без файла → 400 | 400 + сообщение |
| AC-06 | корневой `./mvnw -B verify` | e2e (сборка) | Все модули + unit + IT (в т.ч. существующие `*IT` engine/model не регрессируют) | BUILD SUCCESS |
| AC-07 | live-проверка маршрута gateway + `ProcessesApiIT.startProcessNotRegressed` | e2e + integration | `GET /api/v1/processes` и `POST /api/v1/processes` через gateway → корректный ответ; same-origin без CORS | **ожидалось 200/201; фактически 404** (DEF-001) |

## Сценарии интеграционных тестов (зона тестировщика)

### `ProcessesApiIT` (новый, `process-engine/src/test/java/.../it/ProcessesApiIT.java`)

Механизм — по конвенции TASK-003: `@SpringBootTest(webEnvironment=RANDOM_PORT)` +
`@ActiveProfiles("test")` (in-memory H2 `jdbc:h2:mem:*`), клиент — JDK `HttpClient`,
`@LocalServerPort`, `tools.jackson.databind.ObjectMapper`. `@EmbeddedKafka` не нужен:
контракт новых эндпоинтов не зависит от брокера. Multipart-тело собирается вручную
(JDK `HttpClient` не имеет встроенного билдера multipart).

Сценарии (8):

1. `listProcessesReturns200WithSampleDefinitionFields` (AC-02): `GET /api/v1/processes`
   → 200, массив; у `sampleProcess` проверены все 6 полей DTO,
   `deploymentTime` — ISO-8601 UTC с `Z`, `resourceName` = `bpmn/sample-process.bpmn`.
2. `deployValidBpmnReturns201AndAppearsInList` (AC-04): `POST` multipart
   (`test-process.bpmn`) → 201 + DTO; определение видно в списке (тот же deploymentId).
3. `deployValidBpmnWithExplicitNameUsesIt` (AC-04): `POST` multipart с опц. `name`
   → 201 + DTO, processKey корректен.
4. `deployNonXmlFileReturns400` (AC-05, DEC-007 вариант B): мусорная строка с `.bpmn`
   → 400 + сообщение «Некорректный BPMN-файл».
5. `deployInvalidModelBpmnReturns400` (AC-05): корректный XML, нарушенная структура
   → 400 + «Некорректный BPMN-файл».
6. `deployWithoutFileReturns400` (AC-05, AC-03): multipart без части `file` → 400
   + «Не указан файл BPMN».
7. `redeployIdenticalBpmnIsIdempotentSuccess` (DEC-005): повторный деплой идентичного
   BPMN → 201, без новой версии (тот же version и deploymentId — enableDuplicateFiltering).
8. `startProcessNotRegressed` (NFR-05 / не-регресс): существующий
   `POST /api/v1/processes/{processKey}/start` → 202 (существующий), 400 (blank ключ),
   404 (несуществующий).

### Ресурсы (зона тестировщика, `src/test/resources/it/`)

- `test-process.bpmn` — валидный деплой (ключ `itTestProcess`, `historyTimeToLive=30`).
- `invalid-model.bpmn` — корректный XML с невалидной структурой (ведущая к `missing`
  последовательность) → ParseException → 400.

### Live-проверка AC-07 (e2e, Ctrl-сценарий)

Поднимались `process-engine` (8082) и `process-gateway` (8080) из собранных jar;
запросы `GET`/`POST` к `http://localhost:8080/api/v1/processes`. Проверялся маршрут
`/api/v1/processes/**` → engine, включая multipart-форвардинг и same-origin (без CORS).

## Ограничения окружения

- В рамках `mvn verify` gateway-модуль не «видит» живой движок: `GatewayWebIT`
  проверяет только `/` и `/actuator/health` — живая маршрутизация к engine проверяется
  e2e-сценарием (см. AC-07).
- Контейнеры Kafka/модели не поднимались (контракт новых эндпоинтов от них не зависит;
  движок работает на in-memory H2 в тест-профиле / файловом H2 в live-запуске).
