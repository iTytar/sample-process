# Approval: TASK-007 (ARCHITECTURE_APPROVAL)

- Роль: manager
- Раунд: 01
- Итерация: 1/3
- Вердикт: **APPROVED_BY_USER**
- Дата: 2026-12-03

## Сводка решения

**Цель** — боковое меню слева «Задачи / Процессы»; раздел «Процессы»: список загруженных в Camunda процессов + добавление процесса загрузкой BPMN. Затрагивает backend (process-engine + gateway) и UI.

**Ключевые ADR:**
- **ADR-001** — `GET /api/v1/processes`: список определений через `ProcessDefinitionQuery.latestVersion()`, сортировка по времени деплоя; единый DTO `ProcessDefinition`; без пагинации.
- **ADR-002** — `POST /api/v1/processes`: деплой BPMN (multipart `file` + опц. `name`) через `RepositoryService.createDeployment().addInputStream` + `enableDuplicateFiltering`; parse-ошибка → 400 (`InvalidBpmnException`), прочие ошибки движка → 500 («не маскировать», наследует ADR-005 TASK-003). Повторный деплой идентичного BPMN — идемпотентный успех (DEC-005).
- **ADR-003** — маршрут gateway `/api/v1/processes/**` → process-engine (8082) **перед** общим `/api/v1/**` → model (8081); конфигурация, без CORS и Maven-зависимости.
- **ADR-004** — UI: боковое меню и раздел «Процессы» нативно (без библиотек); переиспользование существующего `Modal`.
- **ADR-005** — переиспользование `tasksApi`/`types/task` (в т.ч. `ApiError`); новые `api/processesApi.ts`, `types/process.ts`; контракт задач не меняется.

**Затрагиваемые файлы:** `process-engine/**` (+контракт), `process-gateway/src/main/resources/application.yml`, `process-ui/frontend/**`. `process-model` и `POST .../start` не изменяются.

**Проверка:** `./mvnw -B verify` (BUILD SUCCESS) + `npm run build`; AC-01..07.

**Риски** (низкие): тип parse-исключения Camunda уточнится при реализации; multipart через gateway проверяется в IT; порядок маршрутов снят явным `order: -1`.

## Ответ пользователя

Пользователь **согласовал** дизайн (итерация 1/3) без замечаний → `APPROVED_BY_USER`. Переход к DEVELOPMENT.
