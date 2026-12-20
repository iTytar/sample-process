# Plan: TASK-009, 02-development, round-01 (backend process-engine, разработчик)

## Закрываемые задачи

| Задача | Содержание | Файлы |
|---|---|---|
| T-01 | DTO `ProcessBpmnDto` (record) + сервисные методы `getProcessBpmn` / `deleteProcess` в `ProcessService` | `dto/ProcessBpmnDto.java` (новый), `service/ProcessService.java` |
| T-02 | Эндпоинты `GET /{processKey}/bpmn` (200 DTO) и `DELETE /{processKey}` (204) в `ProcessController` | `controller/ProcessController.java` |
| T-03 | Unit-тесты `ProcessServiceTest` (Mockito, `RepositoryService`) и `ProcessControllerTest` (MockMvc + mock сервиса), без Spring-контекста, без `./data/h2`, без сети | `service/ProcessServiceTest.java`, `controller/ProcessControllerTest.java` |
| T-04 | Проверка `GlobalExceptionHandler` (404/400/500), финальная сборка `verify`, `changes.md`, контракт для IT-тестов | `exception/GlobalExceptionHandler.java` (правка не требуется), артефакты |

## Порядок и причины

1. **T-01** — сначала сервисный слой и DTO: от него зависят контроллер и тесты.
   - `ProcessBpmnDto` — record с 5 полями (design.md §4.1, ADR-002).
   - `ProcessService.getProcessBpmn(String)`: blank-проверка (400) → `latestVersion().singleResult()` (404 если null) → `repositoryService.getProcessModel(processDefinitionId)` → UTF-8 строка → DTO. Ошибки движка не перехватываются.
   - `ProcessService.deleteProcess(String)`: blank-проверка (400) → все `deploymentId` по ключу через `processDefinitionKey(key).list()`; пусто → 404; для каждого `deleteDeployment(id, true)`; ошибки движка не перехватываются.
2. **T-02** — тонкий контроллер: два новых эндпоинта поверх сервиса. Существующие `GET/POST /processes`, `POST .../start` — не тронуты.
3. **T-03** — unit-тесты: сервис (Mockito, реальный маппинг через моки Camunda), контроллер (MockMvc standalone + mock сервиса + `GlobalExceptionHandler`).
4. **T-04** — проверка `GlobalExceptionHandler`: все три маппинга уже есть → правок не требуется. Сборка `./mvnw -B -pl process-engine test` и `verify`.

## Затрагиваемые файлы (зона записи разработчика)

- `process-engine/src/main/java/net/tyt/process/engine/dto/ProcessBpmnDto.java` — **новый**
- `process-engine/src/main/java/net/tyt/process/engine/service/ProcessService.java` — расширен
- `process-engine/src/main/java/net/tyt/process/engine/controller/ProcessController.java` — расширен
- `process-engine/src/test/java/net/tyt/process/engine/service/ProcessServiceTest.java` — расширен
- `process-engine/src/test/java/net/tyt/process/engine/controller/ProcessControllerTest.java` — расширен
- `artifacts/TASK-009/02-development/round-01/**` — артефакты

## Не затрагивается (запреты)

- `*IT.java`, `src/test/resources/it/**` — зона тестировщика.
- `process-gateway`, `process-model`, корневой `pom.xml`.
- Контракты `POST /api/v1/processes` (multipart) и `POST /api/v1/processes/{processKey}/start`.
- `pom.xml` `process-engine` — backend-зависимости не вводятся (Camunda уже есть).
