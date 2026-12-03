# Изменения — TASK-004, round-01 (разработчик)

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `process-model/src/main/java/net/tyt/process/model/dto/TaskEntry.java` | создан record `TaskEntry(Task task, TaskState currentState)` | строка списка «задача + текущее состояние» (design.md §4.2/§5, ADR-001) | T-01 |
| `process-model/src/main/java/net/tyt/process/model/dto/TaskPage.java` | создан record `TaskPage(content/page/size/totalElements/totalPages)` | кастомный DTO страницы вместо сериализации Spring `Page` (нестабильный JSON, ADR-001) | T-01 |
| `process-model/src/main/java/net/tyt/process/model/exception/InvalidPaginationException.java` | создан `RuntimeException` с полем `parameter` | некорректный `page`/`size` → 400 (design.md §4.1/§6.3) | T-01 |
| `process-model/src/main/java/net/tyt/process/model/repository/TaskStateRepository.java` | добавлен `findLatestByTaskIdIn(Collection<UUID>)` (JPQL с вложенным `max(seq)`) | одно «последнее состояние по набору задач» — без N+1 (design.md §6.2, ADR-001) | T-01 |
| `process-model/src/main/java/net/tyt/process/model/service/TaskService.java` | добавлен `listTasks(int,int)` → `dto.TaskPage` (`@Transactional(readOnly=true)`, 2 запроса, инвариант `IllegalStateException`), + импорты | бизнес-логика списка с пагинацией (design.md §6.1) | T-01 |
| `process-model/src/main/java/net/tyt/process/model/controller/TaskController.java` | добавлен `@GetMapping` (без пути) + `@RequestParam page/size` + нормализация | эндпоинт 6 `GET /api/v1/tasks` (design.md §6.3); существующие 1..5 не изменены | T-01 |
| `process-model/src/main/java/net/tyt/process/model/exception/GlobalExceptionHandler.java` | добавлен `@ExceptionHandler(InvalidPaginationException)` → 400 «Некорректный параметр пагинации» | контракт ошибки 400 (design.md §4.1/§6.3) | T-01 |
| `process-model/src/test/java/net/tyt/process/model/service/TaskServiceTest.java` | +3 теста `listTasks` (пагинация+сорт, пустая страница, инвариант) и импорты | покрытие публичного метода (design.md §13.1) | T-05 |
| `process-gateway/src/main/resources/application.yml` | `routes: []` → маршрут `process-model-api` (`uri http://localhost:8081`, `predicates Path=/api/v1/**`) | маршрут к process-model (design.md §9.1, ADR-004); остальное без изменений | T-02 |
| `process-ui/src/main/java/**` (`ModuleInfo.java`) | удалён | Java-скелет не используется (ADR-002; прецедент DEC-019.2 TASK-002) | T-03 |
| `process-ui/src/test/java/**` (`ModuleInfoTest.java`) | удалён | тест проверял только скелет (`NAME`/статику) — не нужен (ADR-002) | T-03 |
| `process-ui/src/main/resources/static/index.html` | удалён (плейсхолдер) | перекрывается собранным Vite-бандлом; снимает риск конфликта (ADR-002/003) | T-03 |
| `process-ui/pom.xml` | удалена зависимость `spring-boot-starter-test`; добавлены `frontend-maven-plugin` (1.15.1, executions: install-node-and-npm/node v22.11.0/npm 10.9.0, npm ci, npm run build; `workingDirectory=frontend`, `installDirectory=target`) — **первым** — и `maven-resources-plugin` `copy-resources` `copy-frontend-to-classes` (фаза `generate-resources`, `outputDirectory=${build.outputDirectory}/static`) | сборка фронтенда npm-сборкой в Maven-билде и копирование `dist` → `static` (design.md §8.1–8.2, ADR-003); порядок в pom важен | T-03 |
| `process-ui/frontend/package.json` | создан (deps: react/react-dom ^18.3.1, dev: vite ^5.4.x, @vitejs/plugin-react ^4.3.x, typescript ^5.6.x, @types/react(-dom) ^18.3.x; scripts.build → `vite build`) | зависимости и сценарий сборки (design.md §7.2) | T-03 |
| `process-ui/frontend/package-lock.json` | создан (`npm install`, lockfileVersion 3) | воспроизводимая сборка (`npm ci`, NFR-03/AC-05, ADR-003) | T-03 |
| `process-ui/frontend/tsconfig.json`, `tsconfig.node.json` | созданы | TS-конфиг (design.md §7.2) | T-03 |
| `process-ui/frontend/vite.config.ts` | создан (`base:'/'`, `build.outDir:'dist'`, `emptyOutDir:true`, `react()`) | конфигурация Vite (design.md §7.2) | T-03 |
| `process-ui/frontend/index.html` | создан — `<!doctype html>`, `<title>process-ui</title>`, `<div id="root">` | Vite-вход; анкер контракта `GET /` (строка `process-ui`, ADR-003); `<div id="root">` | T-03 |
| `process-ui/frontend/.gitignore` | создан (`node_modules/`, `dist/`) | сборочный мусор фронтенда не коммитится | T-03 |
| `process-ui/frontend/src/main.tsx` | создан — `ReactDOM.createRoot(#root)` + `App` + `styles.css` | точка входа (design.md §7.2) | T-03 |
| `process-ui/frontend/src/App.tsx` | создан — корневой компонент (список + форма + смена состояния) | поведение UI (DEC-002, design.md §7.3) | T-04 |
| `process-ui/frontend/src/api/tasksApi.ts` | создан — `listTasks/createTask/changeState`, **relative** `/api/v1/tasks`, `ApiError` | доступ к API через gateway (same-origin, без CORS/порта, ADR-004) | T-04 |
| `process-ui/frontend/src/types/task.ts` | создан — типы `Task`/`TaskState`/`TaskEntry`/`TaskPage`/`Urgency` | типизация контракта (design.md §4.2/§5) | T-04 |
| `process-ui/frontend/src/components/TaskListView.tsx` | создан — таблица (name/urgency/assignee/createdAt/currentState.state) + пагинация | просмотр списка (FR-01, §7.3) | T-04 |
| `process-ui/frontend/src/components/TaskCreateForm.tsx` | создан — форма name/urgency(select)/assignee, после 201 — перезапрос `page=0` | создание (POST, §7.3) | T-04 |
| `process-ui/frontend/src/components/StateChangeControl.tsx` | создан — поле ввода состояния + кнопка, после 200 — перезапрос текущей страницы | смена состояния (PUT, §7.3) | T-04 |
| `process-ui/frontend/src/styles.css` | создан — стили (таблица, пагинация, формы, ошибки) | оформление UI | T-04 |

## Не менялось (зоны чужих ролей / вне scope)

- `process-gateway/pom.xml` — **без изменений** (ADR-004: маршрут — конфигурация, не зависимость).
- `process-model/pom.xml`, корневой `pom.xml` — без изменений.
- `*IT.java`, `src/test/resources/it/**` — не трогались (зонa тестировщика).
- `01-architecture/**`, `03-testing/**` — не трогались.
- Существующие эндпоинты 1..5 `process-model` — не изменены (контракт TASK-002).
