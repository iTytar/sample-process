# Plan: процесс-engine + gateway (TASK-007, round-01)

- Роль: developer
- Шаг: 02-development, раунд 01
- Основа: `01-architecture/design.md` (§3.1, §4, §7.1), ADR-001/002/003, `tasks.md` (T-01..T-05, T-09), `00-intake/decisions.md` (DEC-001..006)
- Скоуп: **backend** (process-engine) + конфигурация process-gateway. UI-часть (T-10/T-11) выполняется frontend-агентом отдельно.

## Закрываемые задачи

| Задача | Область | Кратко |
|---|---|---|
| T-01 | backend | DTO `ProcessDefinition`, exception `InvalidBpmnException`, методы `listProcesses`/`deployProcess` в `ProcessService` |
| T-02 | backend | Эндпоинты `GET`/`POST /api/v1/processes` в `ProcessController` (существующий `start` не менять) |
| T-03 | backend | Unit-тесты `ProcessServiceTest`, `ProcessControllerTest` (без Spring-контекста) |
| T-04 | backend | `GlobalExceptionHandler`: `InvalidBpmnException`, `MissingServletRequestPartException`, `MaxUploadSizeExceededException` → 400 |
| T-05 | backend | Финальная сборка + контракт для IT (зона тестировщика), фиксация фактического типа parse-исключения |
| T-09 | gateway | Маршрут `process-engine-processes` (`order: -1`) перед общим `/api/v1/**` |

`process-model`, `POST /api/v1/processes/{processKey}/start`, `*IT.java`, `src/test/resources/it/**` — **не затрагиваются** (NFR-05, запреты раунда).

## Порядок работ

1. `dto/ProcessDefinition` (record) — контракт одного определения.
2. `exception/InvalidBpmnException` (extends RuntimeException → 400).
3. `service/ProcessService` — `listProcesses()` (ProcessDefinitionQuery.latestVersion + orderByDeploymentTime.desc) и `deployProcess(file,name)` (DeploymentBuilder + enableDuplicateFiltering, перевод parse → 400).
4. `controller/ProcessController` — `GET` (→ list, 200) и `POST` (multipart, → 201 + DTO); `start` без изменений.
5. `exception/GlobalExceptionHandler` — обработчики 400.
6. `process-gateway/application.yml` — маршрут `process-engine-processes`.
7. Unit-тесты сервиса/контроллера.
8. Сборка `./mvnw -B verify` из корня.

## Трассировка требований

- FR-03/FR-05 (список/деплой) → T-01, T-02, T-05.
- FR-06/AC-05 (400/500, «не маскировать») → T-04, T-05.
- FR-07/AC-07 (доступ через gateway) → T-09.
- NFR-01 (BUILD SUCCESS), NFR-04 (нет секретов), NFR-06 (тонкий контроллер, DI, единый ApiError) → весь round.

## Риски (учтены)

- Точный FQCN parse-исключения Camunda неизвестен → определён экспериментально (см. `changes.md`), вынесен вопрос Q-DEV-01.
- `ProcessDefinition.getDeploymentTime()` отсутствует в Camunda 7.24 → время резолвится через `Deployment` (вынесен вопрос Q-DEV-02).
- Порядок маршрутов gateway → явный `order: -1` (ADR-003).
- Существующий `POST .../start` → не изменяется (разные пути, NFR-05).
