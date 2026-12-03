# ADR-001: Список определений процесса — `GET /api/v1/processes` через `ProcessDefinitionQuery.latestVersion()`, единый DTO `ProcessDefinition`, без пагинации

- Статус: принято
- Дата: 2026-12-03
- Связь: FR-03 (список определений: ключ/имя/версия/время), DEC-001,
  AC-02, design.md §4.1, §9.2

## Контекст

DEC-001 (ответ на Q-MGR-01): раздел «Процессы» должен показывать **список
загруженных в Camunda процессов** (process definitions): ключ, имя, версия, время
деплоя. Запущенные инстансы — вне scope. `process-engine` (standalone-ядро
Camunda 7.24, ADR-001 TASK-003) имеет только `POST .../{processKey}/start`
(ADR-005 TASK-003); эндпоинта списка определений нет. Нужно зафиксировать, как
получать список и что возвращать.

## Варианты

- A) `RepositoryService.createProcessDefinitionQuery().latestVersion()` (
  только актуальная версия каждого `processKey`) + `.orderByDeploymentTime().desc()`;
  возврат `List<ProcessDefinition>` (единый DTO). Без пагинации.
- B) Без `latestVersion()` — возврат **всех** версий каждого определения
  (включая исторические); нужен признак версии/актуальности.
- C) С пагинацией (`page`/`size`) — как у списка задач (TASK-004 ADR-001).
- D) Возврат `org.camunda.bpm.engine.repository.ProcessDefinition` напрямую
  (без DTO).

## Решение

**A.** Эндпоинт `GET /api/v1/processes` → **200** `ProcessDefinition[]`. Запрос:
`repositoryService.createProcessDefinitionQuery().latestVersion()`
`orderByDeploymentTime().desc()`. `latestVersion()` даёт ровно одну (актуальную)
запись на `processKey` — это и есть «загруженные процессы» в терминах DEC-001.
Сортировка по `deploymentTime` desc — новые сверху (наглядно в UI).

Вводится **один** DTO `dto/ProcessDefinition` (record), переиспользуемый для
элементов списка (GET) и для результата деплоя (POST, ADR-002):

```json
{ "processKey": "...", "name": "...", "version": 1,
  "deploymentTime": "2026-12-03T10:00:00.123Z",
  "deploymentId": "...", "resourceName": "sample-process.bpmn" }
```

Маппинг из `org.camunda.bpm.engine.repository.ProcessDefinition` — явный
(построчный, без рефлексии): `getKey()`, `getName()`, `getVersion()`,
`getDeploymentTime()` (→ `Instant`, ISO-8601 UTC с `Z`, ADR-003 TASK-002),
`getDeploymentId()`, `getResourceName()`.

## Обоснование

- **`latestVersion()`** отражает «загруженные процессы» (по одному на ключ) —
  точная семантика DEC-001; вариант B засорял список историческими версиями.
- **Без пагинации (C):** в standalone-локальном контуре определений мало, и
  FR-03 не требует пагинации; полный список проще и достаточно для UI
  (таблица до десятков строк). Если процессов станет много — отдельное решение.
- **Единый DTO (D):** сериализация напрямую Camunda-объекта нестабильна и
  раскрывает внутренний API; DTO — публичный контракт по конвенции проекта
  (ADR-008 TASK-002: по одному DTO на понятие, маппинг явный). Переиспользование
  DTO для POST (ADR-002) — минимум DTO без дублирования.

## Последствия

- `ProcessController` добавляет `GET /api/v1/processes` (тонкий, → `ProcessService.listProcesses()`).
- `ProcessService.listProcesses()` — через `RepositoryService`; единый DTO.
- Ошибки запроса → generic → 500 (единый `ApiError`).
- Порядок/содержимое списка задаётся движком; UI показывает поля DTO.
- ADR-008 TASK-002 (ровно по одному DTO на понятие) соблюдён: добавляется
  `ProcessDefinition`, существующие (StartProcessResponse, ApiError) не меняются.

## Альтернативы / статус

- Отклонено: B (все версии — избыточно, засоряет список), C (нет требования
  пагинации; полный список достаточен), D (нестабильная сериализация Camunda,
  раскрытие внутреннего API).
- Статус: **принято**.
