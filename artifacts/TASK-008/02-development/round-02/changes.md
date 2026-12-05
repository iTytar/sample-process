# Changes: TASK-008 — 02-development, round-02 (backend, DELIVERY_REWORK, DEC-008)

Реализация замечания пользователя на сдаче (DEC-008): признак `launchable`
для задач вычисляется в `process-model` из `process-model.task.initial-state`
(конфигурируемо, DEC-005) и отдаётся в контракте DTO задачи. UI получит иконку
«Запуск» по `task.launchable`, а не по сравнению с литералом `'СОЗДАНА'`.

## process-model — main (зона разработчика)

| Файл | Изменение | Зачем | Задача/пункт |
|---|---|---|---|
| `src/main/java/.../dto/Task.java` | добавлен последний компонент `boolean launchable` + javadoc | признак «может быть запущена в процесс» в контракте задачи; сериализуется как `launchable` | DEC-008 |
| `src/main/java/.../domain/Task.java` | `toDto()` → `toDto(boolean launchable)` (аргумент — внешне вычисляемое значение); javadoc | сущность не знает текущее состояние/initial-state — запускаемость передаёт сервис | DEC-008 |
| `src/main/java/.../service/TaskService.java` | `createTask` → `saved.toDto(true)`; `getTask` → читает текущее состояние (max seq) и `isLaunchable`; `listTasks` → `t.toDto(isLaunchable(st.getState()))`; добавлены приватные `isLaunchable(String)` и `currentStateOf(Task)` | вычисление `launchable = (currentState == initial-state)` (DEC-008, DEC-005); инвариант «непустая история» сохранён | DEC-008 |

> `dto.Task.fromDto` **не изменён**: `launchable` — системное/выводимое поле, в
> конструктор сущности не переносится (§7.2, ADR-008). Изменение асимметрично
> вход/выход: на вход (POST /api/v1/tasks) поле не участвует.

## process-model — unit-тесты (зона разработчика)

| Файл | Изменение |
|---|---|
| `test/.../domain/TaskDtoTest.java` | конструкторы `dto.Task` с `launchable`; `toDto(...)` с аргументом; добавлены `toDtoCarriesLaunchableAsPassed` (true/false пробрасывается), `fromDtoIgnoresLaunchable` (поле не переносится в сущность); round-trip с одинаковым `launchable` |
| `test/.../domain/TaskStateDtoTest.java` | конструктор `dto.Task` в `detachedTask()` — добавлен `launchable` |
| `test/.../service/TaskServiceTest.java` | конструкторы `dto.Task` в вызовах и хелперах `task()`/`bindId()` — добавлен `launchable`; `createTask` → `response.launchable()==true`; `getTask` → стаб чтения состояния + `launchable()==true`; `listTasks` → `launchable` для «В РАБОТЕ»==false и для «СОЗДАНА»==true |
| `test/.../service/TaskEventServiceTest.java` | конструктор `dto.Task` в хелпере `task()` — добавлен `launchable` |

## Не изменялось (зоны вне разработчика)

- `*IT.java` и `src/test/resources/it/**` — **не трогал** (зона тестировщика).
- `01-architecture/**`, `03-testing/**` — без изменений.
- `process-engine/**`, `process-gateway/**` — без изменений (DEC-008 локализован
  в process-model + UI).
- `process-ui/**` — frontend-часть DEC-008 (вне моего скоупа).
