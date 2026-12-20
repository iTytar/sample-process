# Changes: TASK-009, 02-development, round-01 (backend process-engine, разработчик)

## Таблица изменений

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `dto/ProcessBpmnDto.java` | **Новый** record `(String processKey, int version, String deploymentId, String resourceName, String bpmnXml)` с Javadoc | JSON-контракт ответа `GET /api/v1/processes/{processKey}/bpmn` (ADR-002, design.md §4.1) | T-01 |
| `service/ProcessService.java` | Добавлены `getProcessBpmn(String)` и `deleteProcess(String)` + приватные `validateProcessKey` / `readProcessModel` | Реализация получения BPMN-XML последней версии (DEC-003) и каскадного удаления всех версий по ключу (DEC-004, ADR-002/003) | T-01 |
| `controller/ProcessController.java` | Добавлены `@GetMapping("/{processKey}/bpmn")` → `200 ProcessBpmnDto` и `@DeleteMapping("/{processKey}")` → `204` | Новые REST-эндпоинты (design.md §4.1/§4.2, ADR-002/003). Существующие эндпоинты не изменены (NFR-05) | T-02 |
| `service/ProcessServiceTest.java` | +8 тестов (getProcessBpmn 3, deleteProcess 5) | Покрытие новой логики (AC-03/AC-04), Mockito + `RepositoryService`, без Spring-контекста | T-03 |
| `controller/ProcessControllerTest.java` | +6 тестов (GET bpmn 3, DELETE 3) | Покрытие контракта новых эндпоинтов (200/404/400, 204/404/400), MockMvc + mock сервиса | T-03 |
| `exception/GlobalExceptionHandler.java` | **Без изменений** | Уже обрабатывает: `ProcessNotFoundException` → 404, `IllegalArgumentException` → 400, `InvalidBpmnException` → 400, generic → 500. Движковые ошибки не маскируются под 4xx | T-04 |

## Фактический метод получения BPMN-ресурса

- **Использовано:** `RepositoryService.getProcessModel(String processDefinitionId)` → `InputStream` → `readAllBytes()` → `String` в UTF-8 (`StandardCharsets.UTF_8`).
- **Проверено** через `javap` по `camunda-engine-7.24.0.jar`: у интерфейса `org.camunda.bpm.engine.RepositoryService` присутствуют `InputStream getProcessModel(String)`, `void deleteDeployment(String, boolean)`, `createProcessDefinitionQuery()`, `createDeploymentQuery()`.
- **Идентификатор определения:** `org.camunda.bpm.engine.repository.ProcessDefinition` наследует `getId()` от `ResourceDefinition` (вместе с `getKey()`/`getVersion()`/`getDeploymentId()`/`getResourceName()`) — подтверждено `javap`. Для `deleteProcess` по ключу используются `getDeploymentId()` из `processDefinitionKey(key).list()`.
- **Альтернатива не применена:** `getResourceAsStream(deploymentId, resourceName)` требовал бы `deploymentId`+`resourceName` отдельным запросом; `getProcessModel(processDefinitionId)` — прямое соответствие design.md §4.1/ADR-002. Для «Редактировать» нужен BPMN последней версии → `latestVersion().singleResult()`.

## Маппинг 400 / 404 / 500

| Код | Условие | Источник исключения | Где |
|---|---|---|---|
| `400` | пустой/blank `processKey` | `IllegalArgumentException` → `GlobalExceptionHandler.handleBadRequest` | оба эндпоинта |
| `404` | определение/деплой по ключу не задеплоен (в т.ч. уже удалён) | `ProcessNotFoundException` → `GlobalExceptionHandler.handleNotFound` | оба эндпоинта |
| `500` | прочие ошибки движка (чтение ресурса, каскадное удаление) | `ProcessEngineException`/`IllegalStateException`/прочее, **не перехватываются** → `handleGeneric` | оба эндпоинта |

«Не маскировать» (ADR-002/003, наследует ADR-005 TASK-003): `getProcessModel`/`deleteDeployment` прочая ошибка движка переводится в generic → 500 с фиксированным сообщением; клиентская ошибка (отсутствие объекта/пустой ключ) — 404/400. Никакого глухого перевода `ProcessEngineException` в 4xx.

## Контракт для IT-тестов (зона тестировщика)

**`GET /api/v1/processes/{processKey}/bpmn`**
- Валидный ключ деплоенного процесса → `200` + `ProcessBpmnDto` (`processKey`, `version`, `deploymentId`, `resourceName`, `bpmnXml` = BPMN 2.0 XML последней версии, UTF-8). `bpmnXml` парсится как XML и содержит `<bpmn:definitions>` / актуальный `process id`.
- Несуществующий ключ → `404`, `ApiError{status:404, message:"Процесс не найден: {key}"}`.
- Пустой/blank ключ → `400`, `ApiError{status:400}`.
- Ресурс должен отдавать **последнюю** версию (после повторного деплоя изменённого BPMN — `version` инкрементирован, `bpmnXml` соответствует новой версии).

**`DELETE /api/v1/processes/{processKey}`**
- Валидный ключ → `204 No Content`, тело пустое; после этого `GET /api/v1/processes` не содержит ключа (все версии удалены), `GET .../{key}/bpmn` → `404`.
- Повторный DELETE того же ключа → `404` (уже удалён) — понятная ошибка.
- Пустой/blank ключ → `400`.
- Каскадность: удаляются инстансы/история (проверка движком — `RuntimeService`/`HistoryService` пусты по ключу после удаления).
- `500` — достижимо только при искусственном сбое движка (например, повреждение конфигурации БД); проверяется перехватом и подтверждением, что это **не** 4xx.

**Не регрессируют (NFR-05):**
- `POST /api/v1/processes` (multipart) → `201` (валидный BPMN), `400` (пустой/невалидный файл).
- `POST /api/v1/processes/{processKey}/start` → `202`, `400`, `404` (без изменений).

## Примечание

- Никаких секретов/реальных данных не введено; `data/**`, `target/**` в git не попадают.
- New-эндпоинты идут под префиксом `/api/v1/processes/**` → существующий gateway-маршрут `process-gateway` уже покрывает их (конфиг не менялся, NFR-05).
