# ADR-002 (TASK-013): трекер активного шага — JPA-сущность `ProcessStep` (таблица `process_step`) в process-model, ключевая на `processInstanceId`; формат `{id, processInstanceId, stepId, stepName, activeCount, startedAt, updatedAt}`; обновление атомарно в транзакции `TaskEventService.applyProcessEvent`

- Статус: принято (**рев. 2** — 2026-12-20, основание DEC-005 п.1: сущность
  переименована `ActiveProcessStep` → **`ProcessStep`** — в унисон с
  DTO `ProcessStep{id, name}` движка из TASK-012 (`process-engine
  dto/ProcessStep`); таблица `active_process_step` → `process_step`
  (конвенция snake_case таблиц process-model: `task`, `task_state`))
- Ревизии: 1 — 2026-12-20 (`ActiveProcessStep`);
  **2 — 2026-12-20 (действующая)**: имя сущности/таблицы `ProcessStep` /
  `process_step`; добавлен §Взаимодействие с состоянием (COMPLETED →
  оставшийся активный шаг, DEC-005 п.2/3)
- Связь: FR-02, FR-03, NFR-06, design.md §4, §6.3, ADR-005, ADR-006

## Контекст

DEC-002: модель должна **знать** текущие активные (ожидающие) шаги
конкретного инстанса — `step.id` (`taskDefinitionKey`) + `step.name` — чтобы
по клику завершить именно нужный (ADR-005 — какой из нескольких). Активные
шаги приходят в process-model только через `task-events`: `STARTED`
(добавляет), `COMPLETED` (снимает), `PROCESS_COMPLETED` (снимает все).
Требования: идемпотентность/дедупликация в духе `TaskEventConsumer`
(NFR-06, at-least-once), персистентность (переживает рестарт модели),
несколько активных шагов одновременно (параллельные ветки; multi-instance —
один `stepId` может быть активен несколько раз).

**Рев. 2 (DEC-005):** имя сущности приведено к `ProcessStep` (унисон с
DTO движка, DEC-005 п.1). Дополнительно: с состоянием задачи (ADR-006)
трекер связан семантикой `COMPLETED` — после снятия шага состояние
задачи = **первый оставшийся активный шаг** (если есть), иначе
системное «НЕ ОПРЕДЕЛЕНО» (см. §Взаимодействие).

Ключевые ограничения:

- `task_state` — append-only история **состояний** задачи: семантика
  «текущее/набор активных» против append-only — хранить активные шаги там
  нельзя (B ниже). **Рев. 2**: запись `task_state` теперь несёт
  `ProcessStep` (id + name, ADR-006) — но это **состояние** (одна запись =
  одно состояние), а не набор активных шагов.
- Схема БД process-model создаётся/обновляется Hibernate'ом
  (`spring.jpa.hibernate.ddl-auto=update`, ADR-007/DEC-014 — Flyway и
  SQL-миграции удалены): новая сущность = автоматическое создание
  таблицы `process_step`, **скриптов миграций нет** (конвенция проекта).
- NFR-02: 0 новых зависимостей (JPA/H2 уже в process-model).
- UI id шага не знает и не получает **для обращения к движку** (DEC-002) —
  трекер внутренний; наружу — только состояние (ADR-006) и кликабельность,
  выводимая из него.

## Варианты

- **A — отдельная сущность `ProcessStep`** (рев. 2), ключевая на
  `processInstanceId` (не вложенная в `Task`), одна строка на
  `(processInstanceId, stepId)` со счётчиком `activeCount` (выбран):
  - трекер — свойство **инстанса процесса**, а не задачи (задача ↔
    инстанс 1:1 по ADR-007 TASK-008, но концептуально шаг принадлежит
    процессу; отдельная таблица не ломает маппинг `Task`);
  - `activeCount` (≥1) покрывает multi-instance/цикл: один `stepId`
    активен N раз → N `STARTED` / N `COMPLETED`; без счётчика второй
    `COMPLETED` стирал бы запись, пока на движке шаг всё ещё активен;
  - `UNIQUE (process_instance_id, step_id)` — дедупликация строк;
    `STARTED` → атомарный инкремент (или insert `activeCount=1`),
    `COMPLETED` → декремент (0 → удалить строку),
    `PROCESS_COMPLETED` → удалить все строки `pi`;
  - персистентно → восстановимо после рестарта модели;
  - обновление — в той же транзакции `applyProcessEvent`, что и append
    состояния → нет рассинхрона «состояние применилось, а шаг нет».
- **B — вычислять «активный шаг» на лету** из истории `task_state`.
  Отклонено (рев. 1): `taskDefinitionKey` в истории не персистится;
  O(история) на запрос; смешение семантик. Рев. 2: история теперь несёт
  `ProcessStep` (ADR-006), но «набор активных шагов» ≠ «последняя запись
  истории» (параллельные ветки, multi-instance) — B остаётся отклонённым.
- **C — in-memory** (`Map<pi, Set<step>>`) без БД. Отклонено: потеря при
  рестарте process-model → UI после рестарта не видит активный шаг
  (нарушение DEC-001/DEC-003); невоспроизводимость.
- **D — спрашивать движок** (новый REST-endpoint «активные шаги
  инстанса»). Отклонено: изменение process-engine (задача фиксирует
  «только при необходимости» — не требуется); доступность движка нужна бы
  на **каждый** GET списка задач; новый маршрут/контракт.
- **Вариант «коллекция на `Task`»** (one-to-many с FK на задачу) —
  отклонён: шаг принадлежит инстансу; FK на задачу создаёт ложную
  зависимость и каскады; ключевание на `processInstanceId` прямее.

## Решение

**A** (имена — рев. 2, DEC-005 п.1):

- `domain/ProcessStep` (таблица `process_step`):
  - `id` — UUID (система, как `Task`/`TaskState`);
  - `processInstanceId` — VARCHAR(64), NOT NULL (ключ трекинга), индекс;
  - `stepId` — VARCHAR(255), NOT NULL (activity id = `taskDefinitionKey`);
  - `stepName` — VARCHAR(255), NULL (последнее `taskName` из `STARTED`;
    null у узла без label);
  - `activeCount` — INT, NOT NULL, ≥1 (multi-instance);
  - `startedAt` — Instant (время **первого** `STARTED`; «первый по
    порядку старта» — ADR-005);
  - `updatedAt` — Instant;
  - `UNIQUE (process_instance_id, step_id)`.
- `repository/ProcessStepRepository`:
  - `findFirstByProcessInstanceIdOrderByStartedAtAscIdAsc(pi)` (выбор
    шага для клика — ADR-005; и «первый оставшийся» после COMPLETED —
    ADR-006);
  - `findByProcessInstanceIdAndStepId(pi, stepId)`;
  - атомарные `@Modifying` JPQL `activeCount = activeCount + 1 / - 1`
    (защита от lost update при параллельности «HTTP-клик + consumer»);
  - `deleteByProcessInstanceIdAndStepId`, `deleteAllByProcessInstanceId`.
- **Точка обновления** — `service/TaskEventService.applyProcessEvent`
  (единая транзакция с append состояния), вызовы нового
  `service/ProcessStepService` (методы ниже); **путь дедупликации
  (early return по `sourceEventId`) трекер не повторяет** — повторная
  доставка не накручивает `activeCount`.
- `service/ProcessStepService` (конструктор-DI, `@Transactional`
  REQUIRED — в транзакции вызывающего):
  - `recordStarted(pi, stepId, stepName, now)`: строка есть →
    `activeCount+1`, `stepName` = последнее имя, `updatedAt`; нет →
    insert (`activeCount=1`, `startedAt=now`); unique-конфликт при
    параллельном insert → повтор как инкремент;
  - `recordCompleted(pi, stepId)`: строка есть → `activeCount-1`;
    стало 0 → удалить строку; нет → no-op + DEBUG-лог;
  - `clearProcess(pi)`: deleteAll по `pi` (идемпотентно);
  - guards: `pi`/`stepId` blank → no-op.
- **Схема/миграции**: Hibernate `ddl-auto=update` создаёт
  `process_step` при старте (в т.ч. на существующей файловой H2 из
  `.data/`) — SQL-скриптов нет (конвенция ADR-007/DEC-014).
- **Порядок событий**: Kafka — 1 партиция (compose
  `KAFKA_NUM_PARTITIONS=1`; IT `@EmbeddedKafka(partitions=1)`) + 1
  потребитель → события конкретного инстанса обрабатываются по порядку;
  гипотетический out-of-order «COMPLETED раньше STARTED» — no-op,
  сближение при следующем `STARTED` (риск R3, design §15).

## Взаимодействие с состоянием задачи (рев. 2, ADR-006)

Порядок операций в `applyProcessEvent` (одна транзакция):

1. `STARTED` (node-level, непустой `taskDefinitionKey`):
   `recordStarted(pi, key, taskName, now)` → append состояния
   `ProcessStep{key, taskName ?? "! " + key}`;
2. `COMPLETED` (node-level, непустой `taskDefinitionKey`):
   `recordCompleted(pi, key)` → append состояния:
   - **первый оставшийся активный шаг** по
     `findFirstByProcessInstanceIdOrderByStartedAtAscIdAsc(pi)` есть →
     `ProcessStep{stepId, stepName ?? "! " + stepId}` (состояние =
     текущий ожидающий шаг — DEC-005 п.2/3; совпадает с целью
     последующего клика, ADR-005);
   - остальных нет → `ProcessStep{undefined, «НЕ ОПРЕДЕЛЕНО»}`
     (системное состояние, ADR-006);
3. `PROCESS_COMPLETED`: `clearProcess(pi)` → append
   `ProcessStep{completed, «ЗАВЕРШЕНО»}`;
4. прочие (`TASK_*`) → трекер не меняют, состояние — ADR-006.

Примечание: семантика «`COMPLETED` → всегда «НЕ ОПРЕДЕЛЕНО»» (DEC-020
TASK-008) **суперседирована** для in-process-состояний DEC-005: для
одиночной цепочки поведение идентично (остаточных активных нет →
«НЕ ОПРЕДЕЛЕНО» до `STARTED` следующего шага); меняется только случай
параллельных веток — состояние указывает на всё ещё ожидающий шаг
(ранее — «НЕ ОПРЕДЕЛЕНО», хотя процесс ждал: нарушение DEC-001).

## Последствия

- Новые: сущность `ProcessStep` (таблица `process_step`),
  `ProcessStepRepository`, `ProcessStepService` (+unit-тесты), хук в
  `TaskEventService` (T-01, T-02). Существующие unit-тесты
  `TaskEventServiceTest` обновляются под новый конструктор/поведение.
- `service/TaskEventService` — новая state-машина `ProcessStep` (ADR-006):
  маппинг событий → `ProcessStep` + операции трекера.
- Клик (ADR-003/ADR-005) читает трекер: первый активный шаг
  (`startedAt ASC`) → `step.id`/`step.name` в REST-вызов движку.
- Самоисцеление (design §9): engine 404 при клике → коррекция трекера
  (удаление строки/всех строк `pi`).
- Персистентность: трекер переживает рестарт process-model.
- Имена: сущность `domain/ProcessStep` + DTO `dto/ProcessStep` — пара
  «домен + DTO» по конвенции `Task`/`TaskState` (ADR-008 TASK-002);
  одноимённый DTO движка — в другом модуле (process-engine), конфликт
  отсутствует.
