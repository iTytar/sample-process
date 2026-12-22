# ADR-003 — Подход конверсий entity↔domain: toDomain()/fromDomain(), ProcessStepTracker, acknoledged, sourceEventId

Статус: принято (round 1, 2026-12-22)
Основание: FR-02, FR-06, AC-02

## Контекст

Сущности `Task`, `TaskState`, `ProcessStep` (→ `jpa.*Entity`) уже содержат
конверсии `toDto()/fromDto()` (ADR-008 TASK-002). После рефакторинга dto-классы
становятся доменной моделью (`model.domain`), и конверсии переименовываются в
`toDomain()/fromDomain(...)` (FR-02). При этом обнаружены три специальных случая:

1. `TaskEntity` → DTO `Task` сейчас получает аргумент `boolean acknoledged`
   (`toDto(boolean)`), т.к. флаг вычисляется сервисом из истории состояний
   (`stateId == "initial" && processInstanceId == null`) и **не хранится**
   на сущности.
2. `TaskStateEntity.sourceEventId` (Kafka-дедупликация) **не выводится** в
   DTO — поле только персистентное (комментарий в сущности: «В DTO не
   выводится (контракт задач без изменений)»).
3. У `ProcessStepEntity` (трекер активных шагов, таблица `process_step`)
   доменного класса-собрата **нет**: `dto.ProcessStep{id,name}` — это другой
   тип (состояние задачи), а в пакете `domain` simple-имя `ProcessStep`
   уже занято (FR-03). При этом FR-02 требует `toDomain()/fromDomain()` у
   каждой сущности, а FR-06 — domain-типы в публичных сигнатурах сервисов
   (`ProcessStepService.firstActiveStep` сейчас возвращает `Optional<сущность>`).

## Варианты

- **A.** `toDomain()` без аргументов; вычисляемое `acknoledged` сервис ставит
  через новый метод domain-record `Task.withAcknoledged(boolean)`;
  persistence-only `sourceEventId` в domain не переносится; для трекера
  создаётся новый domain-record `ProcessStepTracker` (7 полей 1:1 с
  колонками).
- **B.** Расширить domain-типы: `Task` получает хранимое поле `acknoledged`,
  `TaskState` — поле `sourceEventId` (с `@JsonIgnore`). Round-trip полный, но
  меняется структура domain-записей (FR-03 — «без изменения структуры полей»),
  расширяется канонический конструктор и риск утечки полей в JSON выше.
- **C.** `toDomain()` без домена для трекера: `ProcessStepEntity.toDomain()`
  возвращает `domain.ProcessStep{id=stepId, name=stepName}`. Теряет
  `activeCount`/времена/id строки; искажает семантику (состояние ≠ трекер).

## Решение

Вариант **A**. Точные сигнатуры (design.md §7):

```java
TaskEntity:      Task toDomain();                        // acknoledged = null
                 static TaskEntity fromDomain(Task d);   // null → null
TaskStateEntity: TaskState toDomain();                   // taskId = task.getId();
                 // state = new ProcessStep(stateId, state); sourceEventId — нет
                 static TaskStateEntity fromDomain(TaskState d); // task — detached(id)
ProcessStepEntity: ProcessStepTracker toDomain();        // 7 полей 1:1
                 static ProcessStepEntity fromDomain(ProcessStepTracker d);
```

Правила:

1. **`acknoledged`** — вычисляемое (derived) поле: `toDomain()` возвращает
   `null`; сервис, владеющий логикой (5 мест: `createTask`, `getTask`,
   `associateProcess`, `listTasks` — `TaskService`; `completeStep` —
   `CompleteStepService`), выставляет флаг через
   `Task.withAcknoledged(boolean)`. Логика вычисления (`isAcknoledged`) не
   меняется.
2. **`sourceEventId`** — persistence-only: round-trip `entity→domain→entity`
   сохраняет все поля **доменной** модели (AC-02 формулируется как «все поля
   доменной модели»); в продакшн-пути запись события создаётся напрямую
   `new TaskStateEntity(..., sourceEventId)` на managed-сущности, поле не
   теряется. Зафиксировано unit-тестом.
3. **`ProcessStepTracker`** — новый record в `model.domain`:
   `(UUID id, String processInstanceId, String stepId, String stepName,
   int activeCount, Instant startedAt, Instant updatedAt)`.
   `ProcessStepService.firstActiveStep` → `Optional<ProcessStepTracker>`;
   `TaskEventService.transitionFor` и `CompleteStepService` читают
   `stepId()/stepName()`.
4. **Семантика null:** все `fromDomain` принимают `null` → `null` (как текущие
   `fromDto`).
5. **Мутации managed-сущностей сохраняются:** `TaskEntity.setProcessInstanceId/
   setProcessKey` — public как сейчас (`associateProcess`, резервная запись в
   `TaskEventService`); `TaskStateEntity` — те же public-конструкторы
   (5- и 6-арг.), владелец — `TaskEntity`. Записи пишутся на managed-
   экземплярах из репозитория (паттерн без изменений, транзакции §6 design).
   `fromDomain` в продакшн-пути не используется (только тесты/отсоединённые
   ссылки, как сегодня `fromDto`).
6. **Lazy:** `TaskStateEntity.toDomain()` не инициирует ленивую ссылку `task`
   (берёт `task.getId()`) — текущая конвенция `toDto`.

## Последствия

+ Публичные сигнатуры сервисов — domain (FR-06); entity не проступают наружу
  репозиторного слоя.
+ Round-trip покрыт unit-тестами (3 новых тест-класса, T-04); семантика
  derived/persistence-only полей явно задокументирована и зафиксирована
  тестами.
− `ProcessStepService.firstActiveStep` меняет возвращаемый тип → unit-тесты
  `ProcessStepServiceTest`, `TaskEventServiceTest`, `CompleteStepServiceTest`
  обновляются (mock `ProcessStepEntity` → `ProcessStepTracker`).
− В пакете `domain` два похожих типа: `ProcessStep{id,name}` (состояние) и
  `ProcessStepTracker` (трекер) — имена осознанно различны (риск confusion
  принят; javadoc-ссылки между ними обязательны).
