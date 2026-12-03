# Задачи разработки — TASK-004, round-01

Основа: `design.md` (разделы §4–§9, §13), ADR-001..004, `00-intake/decisions.md`
(DEC-001..005). Все команды — **из корня проекта** (NFR-05), через `./mvnw`.

> **Зона записи разработчика (см. Q-ARCH-01):** помимо стандартных Java-зон
> разработчика (`src/main/**`, `src/test/**` — кроме `*IT.java`, `pom.xml`,
> `artifacts/TASK-004/02-development/**`), расширяется на файлы фронтенда
> `process-ui/frontend/**` и `process-ui/frontend/*`.
> `*IT.java` — зона тестировщика (разработчику писать запрещено).

Запрещено: `*IT.java`, `src/test/resources/it/**` (зона тестировщика),
корневой `.gitignore`, чужой код. Отклонения от дизайна — только через
`questions-to-manager.md` (не «чинить молча», паттерн TASK-001/002).

Порядок: T-01 → T-02 → T-03 → T-04 → T-05 → T-06.

## T-01: process-model — список задач с пагинацией (DTO, репозиторий, сервис, контроллер)

- Зависимости: —
- Действия (design.md §4–§6, ADR-001):
  - `dto/TaskEntry.java` (record: `Task task`, `TaskState currentState`);
  - `dto/TaskPage.java` (record: `List<TaskEntry> content`, `int page`, `int size`,
    `long totalElements`, `int totalPages`);
  - `exception/InvalidPaginationException.java` (в `exception/`);
  - `repository/TaskStateRepository.java` — добавить
    `findLatestByTaskIdIn(Collection<UUID>)` (JPQL, design.md §6.2);
  - `service/TaskService.java` — добавить `listTasks(int page, int size)` →
    `dto.TaskPage` (два запроса: `findAll(PageRequest)` + `findLatestByTaskIdIn`;
    инвариант «у задачи нет состояния» → `IllegalStateException`) —
    `@Transactional(readOnly = true)`;
  - `controller/TaskController.java` — `@GetMapping` (без пути) + `@RequestParam`
    `page`/`size`; нормализация (size ≤ 100, page ≥ 0; `size<=0`/`page<0` →
    `InvalidPaginationException`); нечисловое — штатный `400`;
  - `exception/GlobalExceptionHandler.java` — обработка
    `InvalidPaginationException` → 400 (сообщение «Некорректный параметр пагинации»).
- Критерии готовности:
  - `./mvnw -B -pl process-model test` → BUILD SUCCESS;
  - `GET /api/v1/tasks?page=0&size=20` → `200`, `TaskPage` (поля §4.2);
  - существующие эндпоинты 1..5 не изменены (контракт TASK-002).
- Ожидаемые тесты: `service/TaskServiceTest` (расширение — см. T-04).
- AC: FR-04, AC-04 (данные списка), design.md §14.

## T-02: process-gateway — маршрут к process-model

- Зависимости: T-01 (для сквозной проверки)
- Действия (design.md §9, ADR-004):
  - `process-gateway/src/main/resources/application.yml`: заменить
    `routes: []` на маршрут `process-model-api` (`uri: http://localhost:8081`,
    `predicates: Path=/api/v1/**`). Остальную конфигурацию не менять.
- Критерии готовности:
  - `./mvnw -B -pl process-gateway test` → BUILD SUCCESS;
  - `spring.cloud.gateway.routes` содержит ровно один маршрут на `/api/v1/**`;
  - `process-gateway/pom.xml` **без изменений** (нет зависимости на model);
  - `/` и `/actuator/**` не затрагиваются.
- Ожидаемые тесты: unit smoke `GatewayApplicationTests` (contextLoads) зелёный.
- AC: FR-03 (часть), design.md §14. (Проверку маршрута сквозно — тестировщик в IT.)

## T-03: process-ui — фронтенд-модуль: удаление Java-скелета, Vite+React+TS

- Зависимости: —
- Действия (design.md §7, ADR-002):
  - **удалить** `process-ui/src/main/java/**` (`ModuleInfo.java`),
    `process-ui/src/test/java/**` (`ModuleInfoTest.java`),
    `process-ui/src/main/resources/static/index.html`;
  - создать `process-ui/frontend/`:
    - `package.json` (deps: react ^18.3.1, react-dom ^18.3.1, vite ^5.4.x,
      @vitejs/plugin-react ^4.3.x, typescript ^5.6.x, @types/react ^18.3.x,
      @types/react-dom ^18.3.x; scripts: `build` → `vite build`);
    - `package-lock.json` (генерируется `npm install` — коммитится, NFR-03);
    - `tsconfig.json`, `tsconfig.node.json`;
    - `vite.config.ts` (`base: '/'`, `build.outDir: 'dist'`, `emptyOutDir: true`,
      plugins: `react()`; при желании dev-`server.proxy` — вне scope, не для AC);
    - `index.html` — Vite-вход, **`<title>process-ui</title>`** (анкер контракта
      `GET /`, ADR-003), `<div id="root">`;
    - `src/main.tsx`, `src/App.tsx`, `src/api/tasksApi.ts`, `src/types/task.ts`,
      `src/components/{TaskListView,TaskCreateForm,StateChangeControl}.tsx`,
      `src/styles.css`;
    - `frontend/.gitignore`: `node_modules/`, `dist/`.
  - `process-ui/pom.xml`: удалить `spring-boot-starter-test`; добавить
    `frontend-maven-plugin` (§8.1) и maven-resources-plugin `copy-frontend-to-classes`
    (§8.2). `packaging` — `jar`, `spring-boot-maven-plugin` не добавлять.
- Критерии готовности:
  - `./mvnw -B -pl process-ui verify` → BUILD SUCCESS (скачивает Node → `npm ci`
    → `npm run build` → копирует в `target/classes/static`);
  - `process-ui/target/classes/static/index.html` содержит `process-ui`
    (title) и `<div id="root">`; `process-ui/target/classes/static/assets/index-*.js`
    существует (AC-02);
  - `grep -r "ModuleInfo" process-ui` → 0 совпадений (ADS-002);
  - `grep -r "process-ui" process-ui/target/classes/static/index.html` → «process-ui».
- Ожидаемые тесты: — (frontend-сборка; unit-тестов Java нет после удаления скелета).
- AC: FR-01 (часть — UI каркас/данные), FR-02, AC-02, AC-05, design.md §14.

## T-04: process-ui — поведение UI (просмотр + создание + смена состояния)

- Зависимости: T-03, T-01
- Действия (design.md §7.3, DEC-002):
  - `api/tasksApi.ts`: `listTasks(page,size)` → `GET /api/v1/tasks?page=..&size=..`
    (relative, через gateway, same-origin); `createTask(body)` → `POST /api/v1/tasks`;
    `changeState(id,state)` → `PUT /api/v1/tasks/{id}/state`; обработка ошибок
    (400/404/500) → сообщение пользователю;
  - `types/task.ts`: типы `Task`, `TaskState`, `TaskEntry`, `TaskPage`
    (поля как в §4.2/§5);
  - `TaskListView`: таблица (name, urgency, assignee, createdAt, currentState.state),
    пагинация (пред./след., номер страницы из `TaskPage`);
  - `TaskCreateForm`: name, urgency (select), assignee; после 201 — перезапросить
    `page=0`;
  - `StateChangeControl`: поле ввода состояния (открытое множество) + кнопка;
    после 200 — перезапросить текущую страницу (обновится `currentState`).
- Критерии готовности:
  - `./mvnw -B -pl process-ui verify` → BUILD SUCCESS (frontend-сборка);
  - UI реализует все три действия DEC-002 (просмотр/создание/смена состояния);
    обращение к API — **relative** (без hardcoded-порта, без CORS) (ADR-004);
  - нет `console.log`-мусора, нет закомментированного кода, нет секретов.
- Ожидаемые тесты: — (frontend; сборка/контракт — тестировщик в IT, E2E по желанию).
- AC: FR-01, AC-04, design.md §14.

## T-05: process-model — unit-тесты списка

- Зависимости: T-01
- Действия (design.md §13.1):
  - `service/TaskServiceTest` — расширить: `listTasks`:
    - `findAll(PageRequest)` вызывается с `page`/`size`/сортом `createdAt DESC`;
    - пустая страница → `TaskPage` с `content=[]`, `totalElements=0`, `totalPages=0`;
    - строки — `TaskEntry(task.toDto(), currentState.toDto())`, где `currentState`
      = запись с `max(seq)` (по маппу `findLatestByTaskIdIn`);
    - **ровно 2** обращения к репозиторию (нет N+1): `taskRepository.findAll` +
      `stateRepository.findLatestByTaskIdIn`;
    - у задачи нет состояния → `IllegalStateException`.
- Критерии готовности:
  - `./mvnw -B -pl process-model test` → BUILD SUCCESS, все unit зелёные;
  - unit без Spring-контекста, без `./data/h2`, без сети;
  - все публичные методы `TaskService` (включая `listTasks`) покрыты.
- Ожидаемые тесты: `TaskServiceTest` (Mockito + AssertJ, фикс. `Clock`).
- AC: design.md §14.

## T-06: Финальная проверка и отчёт

- Зависимости: T-05, T-04
- Действия:
  - `./mvnw -B verify` из корня → BUILD SUCCESS (4 модуля + фронтенд-сборка ui;
    surefire unit, failsafe без `*IT` — завершается успешно);
  - (опционально, результат — в `self-check.md`) `./mvnw -B -pl process-ui verify` —
    проверить, что в `target/classes/static` собран фронтенд и `process-ui.jar`
    содержит `static/index.html` + `static/assets/*`;
  - заполнить `02-development/round-01/changes.md` (файл → изменение → причина →
    задача T-NN) и `self-check.md` (команды + результаты, включая версии/расхождения).
- Критерии готовности:
  - корневой `./mvnw -B verify` → BUILD SUCCESS;
  - `changes.md`/`self-check.md` по шаблонам;
  - в git не попали `target/**`, `node_modules/**`, `frontend/dist/**`, `data/**`.
- Ожидаемые тесты: — (сборочная; IT — шаг TESTING).
- AC: NFR-01, AC-01 (частично — финал подтверждает тестировщик), design.md §14.

## Соответствие задач критериям приёмки (IT — зона тестировщика)

| AC | Дизайн | Что делается в round-01 | IT (тестировщик) |
|---|---|---|---|
| AC-01 | §12 | `./mvnw -B verify` (T-06) | финальное подтверждение (TESTING) |
| AC-02 | §8.2–8.3 | сборка ui → `static` с бандлом (T-03) | jar ui содержит `static/index.html` + `static/assets/*` |
| AC-03 | §7.1, §8, §9 | бандл с `process-ui` + маршрут (T-02, T-03) | `GET /` → 200, text/html, тело содержит `process-ui` |
| AC-04 | §7.3 | UI отображает список (T-04) | E2E/сборка: разметка/контракт списка |
| AC-05 | §8.1 | `npm ci` в рамках Maven (T-03) | сборка без ручного npm |
