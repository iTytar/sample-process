# ADR-005 (TASK-012): Единая точка «закончить шаг» — `StepCompletionService`; топик и REST — тонкие адаптеры

- Статус: принято
- Дата: 2026-12-20
- Связь: FR-03/FR-05/FR-07, AC-03/AC-05/AC-07, DEC-002/004/005, ADR-001..004

## Контекст

«Закончить шаг» приходит двумя путями: входной Kafka-топик
(ADR-003) и REST (ADR-004). DEC-005 явно требует: «та же обработка,
что и топик; одна общая обработка». Семантика завершения (ADR-001):
первый активный ожидающий шаг с именем в инстансе →
`taskService.complete(taskId)`; идемпотентность дублей (FR-05).

## Варианты

- **A — один сервис** `StepCompletionService.completeStep(processInstanceId,
  step, comment)`, который оба адаптера вызывают (выбран).
- **B — логика в Kafka-консьюмере, REST дублирует**. Отклонено: дублирование
  поиска/ошибок/логики идемпотентности → рассогласование путей (разные
  коды ошибок, разное поведение на дублях) — прямое нарушение DEC-005.
- **C — логика в контроллере, консьюмер дублирует**. То же, что B, +
  нарушение конвенции «тонкий контроллер».

## Решение

**A.**

- `service/StepCompletionService` (новый, конструктор-DI без `@Value`):
  1. валидация: blank `processInstanceId`/`step` → `IllegalArgumentException`
     (→ 400 в REST);
  2. `RuntimeService.createProcessInstanceQuery()
     .processInstanceId(pi)` — нет активного инстанса →
     `ProcessInstanceNotFoundException` (→ 404);
  3. `TaskService.createTaskQuery().processInstanceId(pi)
     .taskName(step)` → пусто → `ActiveStepNotFoundException` (→ 404);
     иначе **первый** (детерминированная сортировка по id задачи —
     «первый активный» DEC-004; параллельные одноимённые шаги — вне scope);
  4. `taskService.complete(taskId)`; INFO-лог
     «Шаг завершён: processInstanceId=..., step=...» (`comment` — DEBUG).
- REST-адаптер (`ProcessController` → ADR-004): 204 на успех; 404 —
  exception'ы п. 2/3; 400 — п. 1/валидация тела.
- Kafka-адаптер (`StepCompletionConsumer` → ADR-003): успех → INFO + ack;
  `ProcessInstanceNotFoundException`/`ActiveStepNotFoundException` →
  WARN + **ack** (устаревшее/дублирующее сообщение — идемпотентный пропуск,
  FR-05: без бесконечных ределиверий); ошибка парсинга → не ack.
- Транзакционная граница — `taskService.complete()` (своя транзакция
  движка); app-уровневый `@Transactional` не вводится (см. design §8).

## Последствия

- AC-03/AC-07: один путь поведения для топика и REST (одни ошибки, одна
  идемпотентность) — проверяемо одним набором IT (T-07).
- AC-05: рестарт + дубли сообщений безопасны по построению
  (персистентный wait-state, ADR-001; at-least-once, ADR-003).
- Unit-тесты (T-03) покрывают сервис целиком (найдено/не найдено/
  первый из нескольких/blank/assignee не важен); адаптеры тестируются
  тонко (T-04/T-05).
