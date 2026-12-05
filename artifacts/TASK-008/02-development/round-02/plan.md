# Plan: TASK-008 — 02-development, round-02 (backend, DELIVERY_REWORK, DEC-008)

## Контекст

Пользователь на сдаче (DELIVERY, round-01) сделал замечание: убрать хардкод
литерала `'СОЗДАНА'` из UI — перенести в модель. Менеджер зафиксировал **DEC-008**:
признак «задача может быть запущена в процесс» (`launchable`) вычисляется в
`process-model` из `process-model.task.initial-state` (конфигурируемо, DEC-005)
и отдаётся в контракте DTO задачи. UI показывает иконку «Запуск» по `task.launchable`,
а не по сравнению с литералом.

Это **backend-часть** доработки. Frontend-часть (использование `launchable` в
`LaunchControl`/`TaskListView`) — зона `frontend` (вне моего скоупа).

## Закрываемые пункты

| Пункт | Источник | Статус |
|---|---|---|
| Добавить `launchable: boolean` в DTO задачи (process-model) | DEC-008 | закрываю |
| Вычисление `launchable` из `process-model.task.initial-state` в сервисе | DEC-008, DEC-005 | закрываю |
| Сериализация поля как `launchable` в JSON | DEC-008 | закрываю |
| Unit-тесты (DTO, TaskService) с учётом `launchable` | регламент, gate Development | закрываю |
| `*IT.java` / `src/test/resources/it/**` | — | **не трогаю** (зона тестировщика) |

## Порядок работ

1. `dto/Task.java` — добавить поле `boolean launchable` (последний компонент).
2. `domain/Task.java` — `toDto()` → `toDto(boolean launchable)`; javadoc.
3. `service/TaskService.java` — вычислить `launchable`:
   - `createTask` → `saved.toDto(true)` (текущее состояние = initial-state);
   - `getTask` → прочитать текущее состояние (max seq) + `isLaunchable`;
   - `listTasks` → `isLaunchable(st.getState())` для каждой строки.
   - добавить приватные `isLaunchable(String)` / `currentStateOf(Task)`.
4. Обновить unit-тесты:
   - `TaskDtoTest` — новые аргументы, тест `toDtoCarriesLaunchableAsPassed`,
     `fromDtoIgnoresLaunchable`.
   - `TaskStateDtoTest` — аргумент конструктора `dto.Task`.
   - `TaskServiceTest` — аргументы конструктора, стаб состояния в `getTask`,
     проверки `launchable` в `createTask`/`getTask`/`listTasks`.
   - `TaskEventServiceTest` — аргумент конструктора `dto.Task`.
5. Прогнать `./mvnw -B -pl process-model -am test`.

## Затрагиваемые файлы (backend, зона process-model)

- `process-model/src/main/java/net/tyt/process/model/dto/Task.java`
- `process-model/src/main/java/net/tyt/process/model/domain/Task.java`
- `process-model/src/main/java/net/tyt/process/model/service/TaskService.java`
- `process-model/src/test/java/net/tyt/process/model/domain/TaskDtoTest.java`
- `process-model/src/test/java/net/tyt/process/model/domain/TaskStateDtoTest.java`
- `process-model/src/test/java/net/tyt/process/model/service/TaskServiceTest.java`
- `process-model/src/test/java/net/tyt/process/model/service/TaskEventServiceTest.java`

## Вне скоупа (не трогаю)

- `process-ui/**` (frontend-часть DEC-008: передача `task.launchable`).
- `01-architecture/**`, `03-testing/**`.
- `*IT.java` и `src/test/resources/it/**` (зона тестировщика).
- `process-engine/**`, `process-gateway/**` (без изменений по DEC-008).
