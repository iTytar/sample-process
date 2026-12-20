# ADR-002 (TASK-013): трекер активного шага — отдельная JPA-сущность `ActiveProcessStep` (таблица `active_process_step`) в process-model, ключевая на `processInstanceId`; формат `{stepId, stepName, activeCount, startedAt}`; обновление атомарно в транзакции `TaskEventService.applyProcessEvent`

- Статус: принято (2026-12-20)
- Ревизии: 1 — 2026-12-20 (действующая)
- Связь: FR-02, FR-03, NFR-06, design.md §4, §6.3, ADR-005

## Контекст

DEC-002: модель должна **знать** текущие активные (ожидающие) шаги
конкретного инстанса — `step.id` (`taskDefinitionKey`) + `step.name` — чтобы
по клику завершить именно нужный (ADR-005 — какой из нескольких). Активные
шаги приходят в process-model только через `task-events`: `STARTED`
(добавляет), `COMPLETED` (снимает), `PROCESS_COMPLETED` (снимает все).
Требования: идемпотентность/дедупликация в духе `TaskEventConsumer`
(NFR-06, at-least-once), персистентность (переживает рестарт модели),
несколько активных шагов одновременно (параллельные ветки, требование
«модель знает все»; multi-instance — один `stepId` может быть активен
несколько раз).

Ключевые ограничения:

- `task_state` — append-only история **текстов состояний**: `stepId`
  (`taskDefinitionKey`) в ней не персистится, семантика «текущее» против
  append-only — хранить активный шаг там нельзя (B ниже).
- Схема БД process-model создаётся/обновляется Hibernate'ом
  (`spring.jpa.hibernate.ddl-auto=update`, ADR-007/DEC-014 — Flyway и
  SQL-миграции удалены): новая сущность = автоматическое создание таблицы,
  **скриптов миграций нет** (конвенция проекта).
- NFR-02: 0 новых зависимостей (JPA/H2 уже в process-model).
- UI id шага не знает и не получает (DEC-002) — трекер внутренний; наружу —
  только сигнал «есть активный шаг» (ADR-004).

## Варианты

- **A — отдельная сущность `ActiveProcessStep`**, ключевая на
  `processInstanceId` (не вложенная в `Task`), одна строка на
  `(processInstanceId, stepId)` со счётчиком `activeCount` (выбран):
  - трекер — свойство **инстанса процесса**, а не задачи (задача ↔ инстанс
    1:1 по ADR-007, но концептуально шаг принадлежит процессу; отдельная
    таблица не ломает маппинг `Task` и переживает смену связей);
  - `activeCount` (≥1) покрывает multi-instance/цикл: один `stepId` активен
    N раз → N `STARTED` / N `COMPLETED`; без счётчика (строка-набор) второй
    `COMPLETED` стирал бы запись, пока на движке шаг всё ещё активен;
  - `UNIQUE (process_instance_id, step_id)` — дедупликация строк;
    `STARTED` → атомарный инкремент (или insert `activeCount=1`),
    `COMPLETED` → декремент (0 → удалить строку),
    `PROCESS_COMPLETED` → удалить все строки `pi`;
  - персистентно → восстановимо после рестарта модели;
  - обновление — в той же транзакции `applyProcessEvent`, что и append
    состояния → нет рассинхрона «состояние применилось, а шаг нет».
- **B — вычислять «активный шаг» на лету** из истории `task_state`
  (последний `STARTED` без `COMPLETED`). Отклонено: `taskDefinitionKey` в
  `task_state` не персистится (только текст состояния) — `stepId`
  восстановить нельзя; O(история) на каждый запрос; смешение семантик.
- **C — in-memory** (`Map<pi, Set<step>>`) без БД. Отклонено: потеря при
  рестарте process-model → UI перестаёт видеть активный шаг, хотя процесс
  ждёт (нарушение DEC-001/DEC-003 после рестарта); невоспроизводимость.
- **D — спрашивать движок** (новый REST-endpoint «активные шаги инстанса»).
  Отклонено: изменение process-engine (задача фиксирует «только при
  необходимости» — не требуется: события уже несут всё нужное); доступность
  движка нужна бы на **каждый** GET списка задач; новый маршрут/контракт.
- **Вариант «коллекция на `Task`»** (embedded/one-to-many с FK на задачу) —
  отклонён: шаг принадлежит инстансу (см. A); FK на задачу создаёт ложную
  зависимость и требует каскадов при смене связей; ключевание на
  `processInstanceId` прямее и совпадает с ключом событий
  (`data.processInstanceId`).

## Решение

**A** — новая сущность в process-model:

- `domain/ActiveProcessStep` (таблица `active_process_step`):
  - `id` — UUID (система, как `Task`/`TaskState`);
  - `processInstanceId` — VARCHAR(64), NOT NULL (ключ трекинга);
  - `stepId` — VARCHAR(255), NOT NULL (activity id = `taskDefinitionKey`);
  - `stepName` — VARCHAR(255), NULL (последнее `taskName` из `STARTED`;
    null у узла без label);
  - `activeCount` — INT, NOT NULL, ≥1 (multi-instance, см. варианты);
  - `startedAt` — Instant (время **первого** `STARTED`; для «первый по
    порядку старта» — ADR-005);
  - `updatedAt` — Instant;
  - `UNIQUE (process_instance_id, step_id)`, индекс на
    `process_instance_id`.
- `repository/ActiveProcessStepRepository`:
  - `findFirstByProcessInstanceIdOrderByStartedAtAscIdAsc(pi)` (выбор шага
    для клика — ADR-005);
  - `findByProcessInstanceIdAndStepId(pi, stepId)`;
  - `findByProcessInstanceIdIn(pis)` / `existsByProcessInstanceId(pi)`
    (сигнал UI — ADR-004, 1 запрос на страницу, без N+1);
  - атомарные `@Modifying` JPQL `... activeCount = activeCount + 1 / - 1`
    (защита от lost update при параллельности «HTTP-клик + consumer»);
  - `deleteByProcessInstanceIdAndStepId`, `deleteAllByProcessInstanceId`.
- **Точка обновления** — `service/TaskEventService.applyProcessEvent`
  (единая транзакция с append состояния), вызовы нового
  `service/ActiveStepService` (методы ниже); **путь дедупликации не
  повторяет** обновление (повтор `sourceEventId` → early return до записи —
  счётчик не «накручивается» повторной доставкой).
- `service/ActiveStepService` (конструктор-DI, `@Transactional` REQUIRED —
  в транзакции вызывающего):
  - `recordStarted(pi, stepId, stepName, now)`: строка есть → `activeCount+1`,
    `stepName=stepName` (последнее имя), `updatedAt`; нет → insert
    (`activeCount=1`, `startedAt=now`); вставка при unique-конфликте
    (параллельный insert) → повтор как инкремент;
  - `recordCompleted(pi, stepId)`: строка есть → `activeCount-1`; 0 →
    удалить строку; нет → no-op (DEBUG-лог — «COMPLETED без строки»
    допустим: событие до предшествующего `STARTED`, например модель
    стартует позже движка — сближение при следующем `STARTED`);
  - `clearProcess(pi)`: удалить все строки `pi` (идемпотентно).
- **Схема/миграции**: Hibernate `ddl-auto=update` создаёт
  `active_process_step` при старте (в т.ч. на существующей файловой H2 из
  `.data/` при рестарте стенда) — SQL-скриптов нет (конвенция ADR-007/
  DEC-014).
- **Порядок событий**: Kafka — 1 партиция (compose: `KAFKA_NUM_PARTITIONS=1`;
  IT: `@EmbeddedKafka(partitions=1)`) + 1 потребитель → события конкретного
  инстанса обрабатываются по порядку; при гипотетической многопартиционности
  «COMPLETED раньше STARTED» обработан как no-op (риск R3, design §15).

## Последствия

- Новые: сущность, репозиторий, `ActiveStepService` (+unit-тесты), хук в
  `TaskEventService` (T-01, T-02). Существующие unit-тесты
  `TaskEventServiceTest` обновляются под новый конструктор/поведение.
- `GET /api/v1/tasks` и `GET /api/v1/tasks/{id}` несут сигнал
  `hasActiveStep` (ADR-004) — вычисление из трекера.
- Клик (ADR-003/ADR-005) читает трекер: первый активный шаг
  (`startedAt ASC`) → `step.id`/`step.name` в REST-вызов движку.
- Самоисцеление (design §9): engine 404 при клике → коррекция трекера
  (удаление строки/инстанса) в той же транзакции ответа.
- Персистентность: трекер переживает рестарт process-model (в отличие от C).
- `stepId`/`stepName` наружу (в DTO задач) **не попадают** (DEC-002).
