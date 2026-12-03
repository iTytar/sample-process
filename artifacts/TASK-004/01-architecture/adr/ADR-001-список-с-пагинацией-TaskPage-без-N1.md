# ADR-001: Список задач с пагинацией — кастомный `TaskPage` + один JPQL-запрос «текущее состояние»

- Статус: принято
- Дата: 2026-12-03
- Связь: DEC-001, DEC-004, FR-01/FR-04, design.md §4–§6, ADR-008 (TASK-002)

## Контекст

В `process-model` нет эндпоинта списка задач (TASK-002 §7.1 «не предусмотрен»).
DEC-001/DEC-004 требуют `GET /api/v1/tasks?page=..&size=..` → страница, где
**каждый элемент включает текущее состояние** задачи. Нужно решить:

1. как реализовать пагинацию (Spring Data Pageable),
2. как получить «текущее состояние» (запись с `max(seq)`) для всех задач
   страницы **без N+1**,
3. какую форму ответа отдать (Spring `Page` или кастомный DTO),
4. как вписать это в правила ДТО TASK-002 (ADR-008: «ровно 2 DTO, по одному
   на сущность»).

## Варианты

- A) **Spring Data Pageable** + `findAll(Pageable)` (LIMIT/OFFSET на уровне БД);
  «текущее состояние» — отдельным **одним** JPQL-запросом
  `select ... where task.id in :ids and seq = (select max...)`;
  ответ — **кастомные** `dto.TaskEntry` (task + currentState) и `dto.TaskPage`
  (content + page/size/totalElements/totalPages). Два запроса на страницу, без N+1.
- B) Только Spring Data Pageable; «текущее состояние» — циклом по задачам
  (`findFirstByTaskIdOrderBySeqDesc` на каждую). Просто, но **N+1**.
- C) Ответ — сериализация `org.springframework.data.domain.Page`
  напрямую (без кастомного DTO). Минус кода, но нестабильный/шумный JSON
  (вложенный `pageable`, `sort`), несущий внутреннюю структуру Spring Data.
- D) Один «тяжёлый» JPQL-запрос, возвращающий join задачи и последнего
  состояния напрямую (проекция) — без `Pageable`, но пагинацию/метаданные
  (`totalElements`/`totalPages`) придётся считать вручную; сложнее поддержка.

## Решение

A.

## Обоснование

- Пагинация на уровне БД через Spring Data `Pageable` — стандартный и
  минимальный путь: `findAll(PageRequest)` даёт `Page` с
  `totalElements`/`totalPages` без ручного подсчёта. Сортировка по умолчанию —
  `createdAt DESC` (новые сверху).
- Один JPQL-запрос «последнее состояние по набору id» устраняет **N+1**
  (вариант B отклонён): для страницы (≤ 100) — ровно две выборки.
  `UNIQUE (task_id, seq)` (ADR-006 TASK-002) гарантирует единственность
  `max(seq)` → корректность «текущего состояния».
- Кастомные `TaskPage`/`TaskEntry` (вариант C отклонён): сериализация Spring
  `Page` нестабильна и несёт внутренние поля (вложенный `pageable`,`sort`),
  чего в публичном API быть не должно. Свой DTO — стабильный контракт.
- Относительно ADR-008 (TASK-002 «ровно 2 DTO»): тот принцип касается
  «по одному ДТО на сущность» — `dto.Task` и `dto.TaskState` **остаются
  без изменений** (по одному на сущность). Список — новая форма агрегации
  («задача + состояние» + метаданные), она не сводится к одной сущности,
  поэтому вводятся **дополнительные** DTO агрегации (не нарушая ADR-008).

## Последствия

- `TaskController`: новый `@GetMapping` (без пути) + `@RequestParam(defaultValue=...)`
  `page`/`size`; валидация/нормализация (size ≤ 100, page ≥ 0; нечисловое → 400).
- `TaskService.listTasks(page, size)` → `dto.TaskPage`; `@Transactional(readOnly = true)`.
- `TaskStateRepository.findLatestByTaskIdIn(Collection<UUID>)` — JPQL с вложенным
  `max(seq)`; при пустой коллекции запрос не выполняется.
- Новые DTO `dto.TaskEntry`, `dto.TaskPage` (records, без Bean Validation —
  только выход).
- Новый exception `InvalidPaginationException` (→ 400) + обработка в
  `GlobalExceptionHandler` (TASK-002 §7.3).
- Существующие эндпоинты `POST /`, `GET /{id}`, `history`, `state`, `PUT .../state`
  не меняются (TASK-002 контракт сохраняется).
- UI (TASK-004 §7.3) потребляет `GET /api/v1/tasks` через gateway.
