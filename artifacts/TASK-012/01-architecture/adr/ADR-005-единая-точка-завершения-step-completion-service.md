# ADR-005 (TASK-012): Единая точка «закончить шаг» — `StepCompletionService`; корреляция по **`id` шага** (`taskDefinitionKey`); топик и REST — тонкие адаптеры

- Статус: принято (**рев. 2** — 2026-12-20, основание DEC-008 п.2/3: корреляция по `id`, `ProcessStep{id,name}`, мягкая сверка `name`)
- Ревизии: 1 — 2026-12-20 (корреляция по имени шага, `taskQuery.taskName`);
  **2 — 2026-12-20 (действующая)**: `taskQuery.taskDefinitionKey(step.id)`
- Связь: FR-03/FR-05/FR-07, AC-03/AC-05/AC-07, DEC-002/004, **DEC-008 п.2/3**, ADR-001..004

## Контекст

«Закончить шаг» приходит двумя путями: входной Kafka-топик (ADR-003) и REST
(ADR-004). DEC-005: «та же обработка; одна общая обработка».
**DEC-008 п.2 (рев. 2)**: в качестве идентификатора шага используется **`id`
шага** (activity id из моделлера = `taskDefinitionKey` Camunda), а не имя:
имя (label) — пользовательский текст (может меняться, дублироваться),
id — стабильный уникальный ключ узла. **DEC-008 п.3**: имя передаётся тоже —
DTO `ProcessStep{id, name}` (информационное: симметрия с `STARTED`,
design §5.4).

Семантика ожидания (ADR-001): ожидающий шаг = активная user-задача
(`taskDefinitionKey` = id узла, `name` = label узла).

## Варианты

- **A — один сервис** `StepCompletionService`, который оба адаптера
  вызывают (выбран; рев. 2 — поиск по `taskDefinitionKey`).
- **B — логика в Kafka-консьюмере, REST дублирует**. Отклонено (как в
  рев. 1): дублирование поиска/ошибок/идемпотентности → рассогласование
  путей — прямое нарушение DEC-005.
- **C — логика в контроллере**. То же, что B, + нарушение конвенции
  «тонкий контроллер».
- **D (альтернатива рев. 2) — строгая сверка `name`** (mismatch → 400).
  Отклонено: `id` — ключ корректности; отказ по имени (опечатка/свежая
  версия label'а) — ложный негатив без выигрыша; `name` — диагностика
  (WARN), design §5.3.

## Решение

**A** (алгоритм рев. 2).

`StepCompletionService.completeStep(String processInstanceId, ProcessStep step, String comment)`:

1. Валидация: blank `processInstanceId` / `step == null` / blank
   `step.id` → `IllegalArgumentException` (→ 400 в REST).
2. `RuntimeService.createProcessInstanceQuery().processInstanceId(pi)` —
   нет активного инстанса → `ProcessInstanceNotFoundException` (→ 404).
3. `TaskService.createTaskQuery().processInstanceId(pi)
   .taskDefinitionKey(step.id)` → пусто → `ActiveStepNotFoundException`
   (→ 404, «Активный шаг с id «{id}» не найден в инстансе {pi}»);
   иначе **первый** (детерминированная сортировка по id задачи — «первый
   активный»; параллельные шаги с одинаковым id — вне scope, R2).
4. **Мягкая сверка имени**: если `step.name` передан и
   `task.getName() != null` и не совпадает → **WARN-лог**
   («mismatch name: передано X, у задачи Y») — завершение **не
   блокируется** (R8: узел без label — сверка не применяется).
5. `taskService.complete(taskId)`; INFO «Шаг завершён:
   processInstanceId=..., stepId=..., stepName=...» (`comment` — DEBUG).

Адаптеры (без изменений относительно рев. 1, кроме поля):

- REST (ADR-004 рев. 2): 204 на успех; 404 — п. 2/3; 400 — п. 1/валидация.
- Kafka (ADR-003 рев. 2): успех → INFO + ack; п. 2/3 → WARN + **ack**
  (устаревшее/дублирующее — идемпотентный пропуск, FR-05); невалидное
  сообщение → не ack.

Транзакционная граница — `taskService.complete()` (своя транзакция
движка); app-уровневый `@Transactional` не вводится (design §8).

## Последствия

- AC-03/AC-07 (рев. 2): один путь поведения для топика и REST по `id`;
  `name` — информационный; проверяемо одним набором IT (T-07), в т.ч.
  негатив: сообщение с чужим `id` → шаг не завершён.
- AC-05: рестарт + дубли безопасны по построению (ADR-001/003).
- R12: изменение activity id в моделлере → старые сообщения с прежним id
  не найдут шаг (404/WARN) — принято (id — стабильный ключ версии).
- Unit-тесты (T-03): найдено по `taskDefinitionKey`/не найден/первый из
  нескольких/blank `id`/mismatch name → WARN без блокировки/assignee не
  влияет.
