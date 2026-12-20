# ADR-002: `GET /api/v1/processes/{processKey}/bpmn` — получение текущего BPMN-XML (последней версии) в JSON DTO, 404 при отсутствии, «не маскировать»

- Статус: принято
- Дата: 2026-12-06
- Связь: FR-03/FR-06 (загрузка текущей схемы для «Редактировать»), DEC-003,
  AC-03, design.md §4.1, наследует ADR-005 TASK-003 («не маскировать»)

## Контекст

DEC-003: кнопка «Редактировать» — загрузка текущей схемы (**последней версии**
определения) в моделлер. Нужен backend-эндпоинт, возвращающий BPMN-XML текущего
определения. Существующий `GET /api/v1/processes` возвращает только метаданные
определения (список), без содержимого.

## Варианты

- A) `GET /api/v1/processes/{processKey}/bpmn` — JSON DTO `ProcessBpmnDto`
  (`processKey, version, deploymentId, resourceName, bpmnXml`), полученный через
  `latestVersion()` → `repositoryService.getProcessModel(processDefinitionId)`.
  Успех — `200`; нет процесса → `404`; пустой ключ → `400`; ошибки движка → `500`.
- B) Тот же путь, но возврат **сырого** XML (`application/xml`) без DTO.

## Решение

**A.** Эндпоинт возвращает JSON-объект `ProcessBpmnDto` (единый стиль API —
JSON DTO, `ApiError`/`GlobalExceptionHandler`, ADR-001 TASK-007):
- ключ — `@PathVariable`; пустой/blank → `IllegalArgumentException` → 400;
- определение — `createProcessDefinitionQuery().processDefinitionKey(key)
  .latestVersion().singleResult()` (DEC-003: последняя версия); не найдено →
  `ProcessNotFoundException(processKey)` → 404;
- содержимое — `repositoryService.getProcessModel(processDefinitionId)` →
  `InputStream` → строка UTF-8 → `bpmnXml`.

`dto/ProcessBpmnDto` (record): `(String processKey, int version, String deploymentId,
String resourceName, String bpmnXml)`.

**Коды ошибок:** `400` (пустой ключ), `404` (процесс не задеплоен), `500` (прочие
ошибки движка — **не маскируются**).

## Обоснование

- **JSON-контракт (A vs B)**: консистентно с остальным API (все ответы —
  JSON DTO), `ApiError`-обработка единая (и успех, и ошибка — JSON), фронтенду не
  нужно разбирать и `application/xml`, и JSON-ошибку. Возврат полей
  `processKey`/`version`/`deploymentId`/`resourceName` позволяет фронтенду
  корректно сформировать имя файла при обратном деплое (ADR-001) и показать
  версию.
- **`latestVersion()`** — прямое соответствие DEC-003 «текущая (последняя)
  версия», а не произвольная.
- **Не маскировать** (наследует ADR-005 TASK-003): отсутствие процесса — ошибка
  запроса клиента (404); сбой чтения ресурса/движка — 500, реальная причина в
  ERROR-логе, никакого перевода `ProcessEngineException` в 4xx.

## Последствия

- `ProcessController` добавляет `GET /{processKey}/bpmn` (тонкий, → `ProcessService`).
- `ProcessService.getProcessBpmn(String processKey)` — проверка ключа, запрос
  последней версии, чтение `getProcessModel`, маппинг в `ProcessBpmnDto`.
- `dto/ProcessBpmnDto` (новый record); новых исключений не требуется
  (`ProcessNotFoundException`/`IllegalArgumentException` уже обрабатываются).
- Существующие `GET /processes`, `POST /processes`, `POST .../start` — без
  изменений. Путь `.../{key}/bpmn` не пересекается с `.../{key}/start` (разный
  суффикс).

## Альтернативы / статус

- Отклонено: B (сырой XML — нарушение единого JSON-стиля, раздельная обработка
  success/error ответа на фронте). Статус: **принято**.
