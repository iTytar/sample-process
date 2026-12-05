# Changes: TASK-008 — 02-development, round-03 (backend, REWORK, DEF-001)

Устранение blocker `DEF-001` по решению менеджера **DEC-009**: в record DTO
`dto.Task` примитивный `boolean launchable` заменён на boxed `Boolean launchable`,
чтобы `POST /api/v1/tasks` без поля `launchable` не падал на
`Cannot map 'null' into type 'boolean'` (Jackson 3, `FAIL_ON_NULL_FOR_PRIMITIVES`).
Регресс контракта восстановлен (NFR-05, AC-05, AC-06); контракт JSON в ответе
не изменился — по-прежнему `launchable: true/false`.

## process-model — main (зона разработчика)

| Файл | Изменение | Зачем | Задача/пункт |
|---|---|---|---|
| `src/main/java/.../dto/Task.java` | последний компонент record `boolean launchable` → `Boolean launchable` + уточнён javadoc (boxed; при отсутствии поля на входе — `null`, в ответе — `true/false`) | Jackson 3 при отсутствии входного поля кладёт `null`; в boxed `Boolean` он не падает, а `null` далее не переносится в сущность (§7.2) | DEF-001 (DEC-009) |

> Сопутствующие потребители record DTO `Task` проверены и правок не требуют:
> `domain.Task.toDto(boolean launchable)` — продюсер, параметр примитивный, но
> всегда передаёт реальное значение (автобоксится в `Boolean` на конструкторе);
> `service/TaskService` читает только маппинг через `toDto(...)`; `fromDto` поле
> не переносит (системное, §7.2). Размер record-компонента не менялся — только тип.

## process-model — unit-тесты (зона разработчика)

| Файл | Изменение |
|---|---|
| `test/.../domain/TaskDtoTest.java` | добавлен `dtoAcceptsNullLaunchable`: DTO с `null`-`launchable` создаётся, `launchable()` == null, `fromDto` без ошибок (регрессия DEF-001) |

## Не изменялось (зоны вне разработчика)

- `*IT.java` (TaskApiIT/TaskListIT/PersistenceIT/TaskEventConsumerIT) и
  `src/test/resources/it/**` — **не трогал** (зона тестировщика); все зелёные
  в `verify`.
- `01-architecture/**`, `03-testing/**` — без изменений.
- `process-ui/**` — без изменений (правка в модели не меняет контракт для UI).
- `pom.xml` — без изменений (Jackson настраивать не потребовалось — boxed
  `Boolean` решает без глобальных изменений).
