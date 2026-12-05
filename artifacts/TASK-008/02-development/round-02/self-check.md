# Self-check: TASK-008 — 02-development, round-02 (backend, DELIVERY_REWORK, DEC-008)

## Запущенные команды и результат

| Команда | Результат |
|---|---|
| `./mvnw -B -pl process-model -am test` | **BUILD SUCCESS** — Tests run: 46, Failures: 0, Errors: 0, Skipped: 0 |

Детализация unit-прогона (surefire, только `*Test.java`):

- `TaskEventConsumerTest` — 8 pass;
- `TaskServiceTest` — 18 pass;
- `TaskEventServiceTest` — 5 pass;
- `TaskDtoTest` — 8 pass (в т.ч. новые `toDtoCarriesLaunchableAsPassed`,
  `fromDtoIgnoresLaunchable`);
- `TaskStateDtoTest` — 7 pass.

## Покрытие unit-тестами (зона разработчика)

- `toDto(boolean launchable)` — значение пробрасывается в DTO (`toDtoCarriesLaunchableAsPassed`).
- `fromDto` игнорирует `launchable` (`fromDtoIgnoresLaunchable`) — системное поле, в сущность не переносится.
- `TaskService.createTask` → `launchable == true` (новая задача в начальном состоянии).
- `TaskService.getTask` → чтение текущего состояния; `launchable == true` при состоянии = initial-state.
- `TaskService.listTasks` → `launchable` по текущему состоянию каждой строки (`СОЗДАНА` → true, `В РАБОТЕ` → false).

## Соответствие критериям приёмки / DEC-008

- DEC-008 (backend-часть): признак `launchable` вычислен в `process-model` из
  `process-model.task.initial-state` и отдаётся в контракте DTO задачи;
  сериализуется как `launchable` (компонент record). UI — зона frontend.
- AC-01 (иконка только для запускаемого состояния): теперь источник признака —
  контракт, а не литерал; фактическая отрисовка — зона frontend/тестировщика.
- AC-06 / NFR-05: контракт `PUT /tasks/{id}/state`, история и пагинация — без
  регресса; добавленное поле — расширение (обратная совместимость).

## Известные ограничения

1. **Асимметрия вход/выход DTO `Task`**: `launchable` — выводимое поле; в тела
   POST /api/v1/tasks не передаётся и в сущность не переносится (отражает
   существующую асимметрию системных полей `id`/`createdAt`, §7.2). Это ожидаемо.
2. **`getTask` теперь выполняет чтение текущего состояния** (1 доп. запрос на
   задачу) для вычисления `launchable`. Для singleton-чтения это допустимо;
   список (`listTasks`) по-прежнему делает ровно 2 запроса на страницу (без N+1).
3. `*IT.java` и `src/test/resources/it/**` — **не изменял** (зона тестировщика);
   существующие IT по задаче проверяют наличие/значение отдельных полей и не
   регрессируют от добавления `launchable`. Если тестировщик захочет проверить
   `launchable` в IT — это его зона.
4. Frontend-часть DEC-008 (вызов `LaunchControl` с `launchable={entry.task.launchable}`
   и типизация) — зона `frontend`; здесь не выполнялась.

## Очистка среды

Запуск Maven (unit) не оставляет фоновых процессов/контейнеров/стоков.
Временных файлов не создавалось. `@EmbeddedKafka` в данном раунде не
использовался (только unit). Окружение чистое.

## Открытые вопросы

Нет блокирующих. См. `questions-to-manager.md`.
