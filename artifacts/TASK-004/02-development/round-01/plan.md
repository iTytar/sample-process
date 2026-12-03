# План разработки — TASK-004, round-01 (разработчик)

- Роль: developer
- Шаг: 02-development, раунд 01
- Основа: `design.md` §4–§9, §13.1; ADR-001..004; `tasks.md` (T-01..T-06);
  `00-intake/decisions.md` (DEC-001..008).

## Зоны записи (AGENTS.md / Q-ARCH-01 → DEC-007)

- `process-model/src/main/**` (кроме `*IT.java`), `process-model/src/test/**` (кроме `*IT.java`)
- `process-ui/frontend/**`, `process-ui/frontend/*`, `process-ui/pom.xml`
- `process-gateway/src/main/resources/application.yml`
- `artifacts/TASK-004/02-development/round-01/**`

Запрещено: `*IT.java`, `src/test/resources/it/**`, `01-architecture/**`, `03-testing/**`,
корневой `.gitignore`, корневой `pom.xml`.

## Порядок работ (tasks.md: T-01 → T-02 → T-03 → T-04 → T-05 → T-06)

### T-01 — process-model: список задач с пагинацией
- Создать `dto/TaskEntry.java` (record: `Task task`, `TaskState currentState`).
- Создать `dto/TaskPage.java` (record: content/page/size/totalElements/totalPages).
- Создать `exception/InvalidPaginationException.java`.
- `repository/TaskStateRepository` — `findLatestByTaskIdIn(Collection<UUID>)` (JPQL, §6.2).
- `service/TaskService` — `listTasks(page,size)` → `dto.TaskPage` (§6.1, 2 запроса, инвариант).
- `controller/TaskController` — `@GetMapping` (без пути) + `page`/`size` (§6.3).
- `exception/GlobalExceptionHandler` — `InvalidPaginationException` → 400 («Некорректный параметр пагинации»).

### T-02 — process-gateway: маршрут `/api/v1/** → http://localhost:8081`
- `application.yml`: заменить `routes: []` на маршрут `process-model-api` (§9.1). `pom.xml` не менять.

### T-03 — process-ui: удаление Java-скелета + Vite/React/TS + сборка через Maven
- Удалить `src/main/java/**` (ModuleInfo), `src/test/java/**` (ModuleInfoTest),
  `src/main/resources/static/index.html`.
- Создать `frontend/`: package.json, package-lock.json, tsconfig.json, tsconfig.node.json,
  vite.config.ts, index.html (title `process-ui`, `<div id="root">`),
  src/{main.tsx,App.tsx,api/tasksApi.ts,types/task.ts,components/*,styles.css}, `.gitignore`.
- `process-ui/pom.xml`: удалить `spring-boot-starter-test`; добавить `frontend-maven-plugin`
  (первым) + `maven-resources-plugin` `copy-resources` (§8.1–8.2).

### T-04 — process-ui: поведение UI (просмотр + POST + PUT)
- `api/tasksApi.ts` — relative `/api/v1/tasks` через gateway, без CORS/порта.
- `types/task.ts`, `TaskListView`, `TaskCreateForm`, `StateChangeControl`, `App.tsx` (§7.3).

### T-05 — process-model: unit-тесты списка
- Расширить `service/TaskServiceTest` (§13.1): пагинация, 2-запросный доступ, маппинг,
  инвариант. Без Spring-контекста.

### T-06 — финальная проверка
- `./mvnw -B verify` из корня → BUILD SUCCESS.
- Заполнить `changes.md`, `self-check.md`.

## Затрагиваемые файлы

| Файл | Действие | Задача |
|---|---|---|
| process-model/src/main/.../dto/TaskEntry.java | создать | T-01 |
| process-model/src/main/.../dto/TaskPage.java | создать | T-01 |
| process-model/src/main/.../exception/InvalidPaginationException.java | создать | T-01 |
| process-model/src/main/.../repository/TaskStateRepository.java | изменить | T-01 |
| process-model/src/main/.../service/TaskService.java | изменить | T-01 |
| process-model/src/main/.../controller/TaskController.java | изменить | T-01 |
| process-model/src/main/.../exception/GlobalExceptionHandler.java | изменить | T-01 |
| process-model/src/test/.../service/TaskServiceTest.java | изменить | T-05 |
| process-gateway/src/main/resources/application.yml | изменить | T-02 |
| process-ui/src/main/java/** (ModuleInfo) | удалить | T-03 |
| process-ui/src/test/java/** (ModuleInfoTest) | удалить | T-03 |
| process-ui/src/main/resources/static/index.html | удалить | T-03 |
| process-ui/pom.xml | изменить | T-03 |
| process-ui/frontend/** | создать | T-03, T-04 |

## Критерии готовности (tasks.md)
- `./mvnw -B verify` из корня → BUILD SUCCESS.
- process-model unit-тесты зелёные; `process-ui/target/classes/static/index.html` содержит `process-ui`.
- `grep -r ModuleInfo process-ui` → 0.
- Схема зависимостей не нарушена (gateway → ui; model независим).
