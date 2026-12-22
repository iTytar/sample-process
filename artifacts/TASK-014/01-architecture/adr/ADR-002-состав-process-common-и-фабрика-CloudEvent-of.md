# ADR-002 — Точный состав process-common; фабрика CloudEvent.of

Статус: принято (round 1, 2026-12-22)
Основание: DEC-002 (полный список определяет архитектор), FR-04, FR-05

## Контекст

DEC-002 требует вынести в `process-common` все общие (межмодульные) контракты;
в минимум явно входят `EngineOutcome`, `ApiError`, `CloudEvent`,
`TaskEventPayload`. Нужно зафиксировать точный состав и то, что **не**
переносится, чтобы не затронуть внешние контракты (NFR-01).

Разбор дублей (проверено по исходникам):

- `ApiError`: `model.dto.ApiError` и `engine.dto.ApiError` — построчно
  идентичные records (включая `@JsonInclude(NON_NULL)` на `fields` и вложенный
  `FieldError`).
- `CloudEvent`: `model.event.CloudEvent` — чистый record (десериализация
  потребителя); `engine.event.CloudEvent` — тот же record + фабрика
  `of(TaskEvent, payload, EngineProperties)` (зависит от engine-типов).
- `TaskEventPayload`: `model.event` — `String eventType`; `engine.event` —
  enum `TaskEvent eventType` (см. ADR-004).
- `EngineOutcome` — только `model.client`, но является контрактом вызова
  REST model→engine и прямо назван в FR-04.

## Варианты

- **A.** В common: `ApiError`, `CloudEvent` (record + обобщённая фабрика
  `of(String source, String type, TaskEventPayload)`), `TaskEventPayload`,
  `EngineOutcome`. Всё остальное остаётся в модулях.
- **B.** А + объединить `ProcessStep` (model) и `ProcessStep` (engine) в один
  common-класс.
- **C.** А + перенести `TaskEvent` (enum), `CompleteStepRequest`,
  `CompleteStepCommand`, `StartProcess*` и т.д.

## Решение

Вариант **A**. Состав `net.tyt.process.common` (4 класса):

| Пакет | Класс | Примечание |
|---|---|---|
| `api` | `ApiError` (+`FieldError`) | идентичен обоим текущим дублям |
| `event` | `CloudEvent` | record + `of(source, type, payload)` |
| `event` | `TaskEventPayload` | `String eventType` (ADR-004); 6-арг. конструктор сохранён |
| `engine` | `EngineOutcome` (+`Kind`, фабрики) | без изменений по коду |

**Фабрика:** обобщённый `CloudEvent.of(String source, String type,
TaskEventPayload data)` в common: `specversion="1.0"`, `id=UUID.randomUUID()`,
`subject = pi + ":" + taskDefinitionKey`, `time = payload.timestamp()`,
`datacontenttype="application/json"`. Engine-вызов становится
`CloudEvent.of(props.getKafka().getSource(),
props.getKafka().getTypePrefix() + "." + event.typeSuffix(), payload)`.
Правило конструирования (subject/time) перестаёт дублироваться.

**Не переносится** (почему):

1. `ProcessStep` (model `dto`: `name` 1..100, контракт `PUT /tasks/{id}/state`)
   и `ProcessStep` (engine `dto`: `name` ≤ 512, контракт complete-step). JSON
   форма `{id,name}` одинакова, но ограничения валидации — часть внешнего API:
   объединение (вариант B) либо ослабило бы 400-валидацию model, либо ужало бы
   engine-контракт → нарушение NFR-01. Остаются в своих модулях.
2. `TaskEvent` (engine): Camunda-специфика (node/task-уровень, `typeSuffix()`),
   model не использует (строки). АDR-004.
3. `CompleteStepRequest`/`CompleteStepCommand`/`StartProcessRequest`/
   `StartProcessResponse`/`ProcessDefinition`/`ProcessBpmnDto` — контракты
   только engine (вариант C): model их не потребляет (запуск процесса делает UI
   через gateway; model вызывает у движка только `steps/complete`).
   Клиентский `ProcessEngineClient.CompleteStepRequest` (model) — отдельный
   тип: у него нет поля `comment`; совмещение добавило бы `"comment": null`
   на проводе → NFR-01.
4. `Urgency`, `Task`, `TaskState`, `TaskPage`, `TaskEntry`, `TaskProcessLink` —
   только process-model → `model.domain` (FR-03/FR-07).

**Версии (NFR-04):** common не фиксирует версию `jackson-annotations`
(управляется BOM потребителя: 4.2.0 у model / 4.0.4 у engine). Оба уже
используют пакет аннотаций `com.fasterxml.jackson.annotation` (в Jackson 3 он
сохранён) — совместимость подтверждается существующим кодом обоих модулей.

## Последствия

+ 4 класса, 0 поведенческих изменений; JSON-контракты byte-совместимы
  (IT подтверждают, AC-05).
+ `CloudEvent` model (десериализация) и engine (сериализация) — один тип:
  зеркальность контракта гарантируется модульно, а не конвенцией.
− В engine `CloudEvent.of(TaskEvent, …)` исчезает — unit-тест
  `engine.event.CloudEventTest` адаптируется (ассерты type/subject/time
  сохраняются, вызовы фабрики — новые аргументы).
− `EngineOutcome` переезжает из `model.client` в `common.engine`: все импорты
  model обновляются (T-05); публичный API model для gateway/UI не меняется.
