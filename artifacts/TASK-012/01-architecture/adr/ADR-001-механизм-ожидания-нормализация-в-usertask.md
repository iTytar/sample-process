# ADR-001 (TASK-012): Механизм ожидания шага — нормализация `serviceTask` → `userTask` и единое завершение через `taskService.complete`

- Статус: принято
- Дата: 2026-12-20
- Связь: FR-01/FR-02/FR-03/FR-04/FR-05, AC-02/03/04/05, DEC-001/002/004, NFR-02

## Контекст

Все шаги (serviceTask и userTask) при деплое должны получать единую
стандартную реализацию (DEC-001): шаг входит, остаётся активным и ждёт
внешнего сигнала «закончить шаг» (входной топик/REST, DEC-004), после чего
процесс продолжается. Ожидание должно быть перезапускаемым (FR-05), без
блокировки нитей и без «зависших» инстансов, без новых внешних
зависимостей (NFR-02 — только уже имеющийся Kafka-клиент).

Camunda 7.24 (standalone, без активного job-executor) не имеет готового
примитива «serviceTask ждёт внешнего сигнала»: serviceTask исполняет
делегат синхронно в момент входа; ждать внутри делегата — значит блокировать
нить выполнения.

## Варианты

- **A — `receiveTask`**: при деплое serviceTask преобразуется в
  receiveTask (нативный wait-state, возобновление `runtimeService.signal`).
  Недостатки: (1) completion раздваивается — receiveTask завершается
  `signal(executionId)`, а userTask — `taskService.complete(taskId)`:
  обработчику нужны два разных поиска (execution wait-state по activityName
  + task по name) и два разных завершения; (2) receiveTask не создаёт
  user-задачу (`ACT_RU_TASK` нет) → FR-04/AC-04 («шаг активен, виден в
  Задачах/API состояния») для serviceTask-шагов удовлетворяется только через
  execution-запросы и события; (3) поиск «ожидающего» execution по имени
  узла — менее прямая семантика, чем task-запрос по имени.
- **B — external-task-паттерн** (`camunda:type="external"` + external task
  client): fetch/complete-протокол. Отклонено: новая внешняя зависимость
  (client) и отдельный fetch-цикл — нарушение NFR-02; избыточная
  инфраструктура для одного стандартного шага.
- **C — нормализация в `userTask` + `taskService.complete`** (выбран):
  serviceTask при деплое через REST становится userTask; ожидание =
  персистентная user-задача; завершение — единственный путь
  `taskService.complete(taskId)` по первому активному task'у с именем шага.
- **D — ожидание внутри JavaDelegate** (latch/await в нити исполнения):
  отклонено: блокирует нить на неопределённое время; при рестарте нить
  исчезает → «зависший» инстанс (прямое нарушение FR-05).

## Решение

**C.**

1. Нормализация (механика — ADR-002): при деплое через REST каждый
   `serviceTask` → `userTask` (id, name, documentation, flows,
   boundary-события сохраняются; camunda-реализации и extension-элементы
   узла не переносятся). Родные `userTask` не меняются.
2. Единственный ожидающий примитив — userTask: персистентный wait-state
   (`ACT_RU_TASK`), без джоб, без job-executor, без блокировки нитей.
3. Завершение (ADR-005): `StepCompletionService.completeStep(pi, step,
   comment)`: активный инстанс → `TaskService.createTaskQuery()
   .processInstanceId(pi).taskName(step)` → первый (детерминированная
   сортировка) → `taskService.complete(taskId)`.
4. `STARTED`/`COMPLETED` для всех шагов — существующий глобальный
   parse-listener (TASK-010) покрывает `parseUserTask`; новых событий/
   топиков на выходе нет (DEC-003).

## Последствия

- FR-04/AC-04 максимально сильное: ожидающий шаг — user-задача (видна в
  TaskService-запросах + через `STARTED` — в разделе «Задачи» UI).
- FR-05 по построению: состояние в H2; Kafka at-least-once + ручной ack
  (ADR-003) перекрывают crash до ack; дубли идемпотентны.
- NFR-02: только Camunda API + существующий `spring-boot-starter-kafka`;
  `process-engine/pom.xml` не меняется.
- Обработчик завершения не различает тип исходного узла (DEC-001/002):
  одна семантика, одна идемпотентность, один набор тестов.
- Ограничение (R4): нормализуется только `serviceTask` (scope FR-01);
  прочие task-типы — поведение как до TASK-012.
