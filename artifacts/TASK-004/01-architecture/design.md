# Design: TASK-004 — UI-интерфейс списка задач (process-ui на TypeScript/React), список с пагинацией в process-model, маршрут gateway к model

- Роль: architect
- Раунд: 01
- Ревизия: 1 (2026-12-03)
- Входы: `00-intake/requirements.md`, `00-intake/decisions.md` (DEC-001..DEC-005),
  `00-intake/questions.md` (Q-MGR-01..05 → DEC-001..005),
  `artifacts/TASK-001/01-architecture/design.md` (+ ADR-004 отдача ui статикой, ADR-006 WebFlux),
  `artifacts/TASK-002/01-architecture/design.md` (контракт REST process-model, DTO, даты, конвенции),
  `process-model/pom.xml`, `process-gateway/pom.xml`, `process-ui/pom.xml`, корневой `pom.xml`,
  `process-model/src/main/java/net/tyt/process/model/**`, `process-gateway/src/main/resources/application.yml`,
  `process-ui/src/main/resources/static/index.html`, `process-ui/src/main/java/net/tyt/process/ui/ModuleInfo.java`,
  `process-gateway/src/test/java/net/tyt/process/gateway/GatewayWebIT.java`,
  `AGENTS.md`, `references/stacks/java-spring.md`
- Статус: READY_FOR_DEVELOPMENT (см. `step.json`)

## История ревизий

- **Ревизия 1** (2026-12-03): исходный дизайн. Реализует DEC-001..DEC-005.
  Новые ADR-001..004; конвенции и контракты process-model наследуются от TASK-002
  (без изменений существующих эндпоинтов 1..5).

## 1. Контекст и цели

Расширить существующий многомодульный проект (4 модуля: `process-gateway`,
`process-ui`, `process-model`, `process-engine`) **сквозным сценарием**:

1. **process-model** — добавить эндпоинт **списка задач с пагинацией**
   `GET /api/v1/tasks?page=..&size=..`, где каждый элемент списка включает
   **текущее состояние** задачи (DEC-001, DEC-004).
2. **process-ui** — превратить Java-скелет в **полноценный фронтенд-модуль**
   на TypeScript + React + Vite (DEC-003, DEC-005); фронтенд собирается npm-сборкой
   **в рамках Maven-билда** и упаковывается в jar `process-ui`.
3. **process-gateway** — настроить маршрут `/api/v1/** → http://localhost:8081`
   (DEC-001); **продолжает отдавать** UI на рутовой странице `GET /` (ADR-004 TASK-001).

Стек (наследуется): Java 21, Spring Boot 4.2.0, Maven wrapper 3.9.16,
groupId `net.tyt.process`. Фронтенд — TypeScript + React, сборка Vite (DEC-005),
инструмент Maven-интеграции — frontend-maven-plugin (DEC-003).

### Почему UI тянет данные через gateway

Браузер обращается **только** к `process-gateway` (порт 8080), который
проксирует `/api/v1/**` на `process-model` (8081). Это даёт same-origin-доступ
(нет CORS), единую точку входа и соответствие DEC-001.

## 2. Границы решения и что вне scope

Входит:

- `process-model`: эндпоинт списка `GET /api/v1/tasks` с пагинацией (DEC-004),
  новый DTO страницы/элемента списка, репозиторный запрос «текущее состояние
  по набору задач» (без N+1), метод сервиса, unit-тесты;
- `process-ui`: полностью построенный фронтенд-модуль (Vite + React + TS),
  сборка через frontend-maven-plugin, вывод в `target/classes/static`;
- `process-gateway`: маршрут `/api/v1/** → http://localhost:8081` в
  `application.yml` (конфигурация, **без Maven-зависимости**).

Вне scope (requirements.md + решения):

- аутентификация/авторизация;
- реальные рабочие данные (только контракт/тестовые);
- Docker/CI-инфраструктура;
- любой новый функционал process-model, кроме списка с пагинацией;
- изменение существующих эндпоинтов `POST /`, `GET /{id}`, `history`, `state`,
  `PUT .../state` (контракт TASK-002 не меняется);
- удаление/редактирование задач;
- retry/оптимистичная блокировка при параллельных `changeState` (ADR-006 TASK-002);
- «горячий» dev-режим Vite (vite dev server) — **не требуется** для AC:
  сборка идёт через Maven, UI отдаётся gateway'ем.

## 3. Схема модулей и зависимостей (не меняется — DEC-005 TASK-001)

```text
        process-gateway (Spring Boot app, WebFlux + Spring Cloud Gateway, 8080)
               │
               └──(compile)──► process-ui (jar: Vite-бандл в static/ + pom)
               │
   (маршрут /api/v1/** → http://localhost:8081 — КОНФИГУРАЦИЯ, не Maven-зависимость)
               │
               ▼
        process-model (Spring Boot app, MVC, 8081)   ← независимый
```

- Единственная межмодульная **Maven-зависимость** — `process-gateway → process-ui`
  (`compile`), как в TASK-001 (ADR-002/TASK-001, DEC-005).
- Связь gateway → model — **маршрут в `application.yml`** (config), а не
  Maven-зависимость: `process-model` остаётся **независимым** модулем (NFR-05).
- `process-engine` не затрагивается.

Проверка (AC): `./mvnw -B dependency:tree` — в `process-ui`, `process-model`,
`process-engine` поддерево `net.tyt.process` пусто; в `process-gateway` — ровно
одна ветка `net.tyt.process:process-ui`.

## 4. process-model: эндпоинт списка задач с пагинацией (DEC-004)

### 4.1 Контракт `GET /api/v1/tasks?page=..&size=..`

| Метод | Путь | Описание | Успех | Ошибки |
|---|---|---|---|---|
| 6 | GET | `/api/v1/tasks?page=&&size=` | Список задач (страница), каждый элемент — задача + **текущее состояние** | `200`, `TaskPage` | 400, 500 |

- **Пагинация на уровне БД** через Spring Data `Pageable` / `PageRequest`:
  `page` — индекс страницы (0-based), `size` — размер страницы. Сортировка по
  умолчанию — `createdAt DESC` (новые сверху).
- Параметры:
  - `page` — целое ≥ 0, **default `0`**;
  - `size` — целое 1..100, **default `20`**; размер > 100 **обрезается до 100**
    (защита от чрезмерной выборки); размер ≤ 0 → `400`.
  - нечисловое или отрицательное значение `page` → `400`
    (`MethodArgumentTypeMismatchException` → сообщение «Некорректный параметр
    пагинации»).
- Элемент списка — пара `task + currentState` (полный `dto.TaskState`),
  `currentState` — запись с `max(seq)` по задаче (FR-03, AC-04 TASK-002).

### 4.2 Тело ответа `TaskPage` (кастомный, стабильный JSON)

Намеренно **не** сериализуем `org.springframework.data.domain.Page`
(его JSON нестабилен: содержит вложенный `pageable`/`sort`, меняющиеся поля) —
для публичного контракта вводится отдельный DTO (ADR-001).

```json
{
  "content": [
    {
      "task": {
        "id": "0f8fad5b-d9cb-469f-a165-70867728950e",
        "name": "Мигрировать сервис",
        "urgency": "HIGH",
        "assignee": "ivan.petrov",
        "createdAt": "2026-12-01T10:00:00.123Z"
      },
      "currentState": {
        "id": "7c9e6679-7425-40de-944b-e07fc1f90ae7",
        "taskId": "0f8fad5b-d9cb-469f-a165-70867728950e",
        "state": "В РАБОТЕ",
        "startedAt": "2026-12-01T11:30:00.456Z",
        "seq": 2
      }
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 45,
  "totalPages": 3
}
```

| Поле | Тип | Описание |
|---|---|---|
| `content` | `TaskEntry[]` | элементы страницы (задача + текущее состояние) |
| `page` | `int` | текущий индекс страницы (0-based) |
| `size` | `int` | размер страницы (фактический) |
| `totalElements` | `long` | всего задач |
| `totalPages` | `int` | всего страниц |

### 4.3 Избегание N+1

Нельзя делать по запросу на каждую задачу — для страницы (≤ 100) выполняется
**две** выборки:

1. `taskRepository.findAll(PageRequest.of(page, size, Sort.by("createdAt").desc()))`
   → `Page<domain.Task>` (LIMIT/OFFSET на уровне БД);
2. один JPQL-запрос «последнее состояние по набору задач»
   (см. §7.2) → `List<TaskState>`, собирается в `Map<taskId, TaskState>`.

Никакого циклового обращения к репозиторию. `toDto()` текущего состояния
использует существующий маппинг (загруженный `task.getId()` на lazy-прокси не
инициализирует связь — как в `getCurrentState`/`history` TASK-002).

### 4.4 Инвариант «начальная запись СОЗДАНА»

Каждая задача транзакционно создаётся с начальной записью `СОЗДАНА` (`seq=1`,
TASK-002 §6.3). Поэтому в `Map<taskId, TaskState>` из JPQL-запроса всегда есть
ровно одна запись на задачу страницы. Если запись отсутствует (нарушение
инварианта) — `IllegalStateException` → 500 (тот же паттерн, что
`getCurrentState` TASK-002 §9).

## 5. Новые DTO process-model (расширение сверх «ровно 2» TASK-002)

ADR-008 TASK-002 зафиксировал «ровно 2 DTO = по одному на сущность» для
*эндпоинтов сущностей*. Список с пагинацией — **новая форма ответа**
(пара «задача + состояние» + метаданные страницы), она не сводится к одному
из двух DTO. Поэтому добавляются DTO **агрегации/страницы** (ADR-001): они не
нарушают ADR-008 (тот касается «по одному на сущность»; `Task` и `TaskState`
остаются по одному на сущность и не меняются).

`dto/TaskEntry` (record): `Task task`, `TaskState currentState` — строка списка.

`dto/TaskPage` (record): `List<TaskEntry> content`, `int page`, `int size`,
`long totalElements`, `int totalPages`.

Оба — без Bean Validation (только выход; вход — параметры запроса, см. §4.1).

`dto.Task` и `dto.TaskState` — **без изменений** (отдельно: `dto.Task` в пакете
`dto.*`, доменная сущность `domain.Task` — та же конвенция FQCN, TASK-002 §8).

## 6. Сервис и репозитории process-model

### 6.1 `TaskService.listTasks(int page, int size)` → `dto.TaskPage`

```java
@Transactional(readOnly = true)
public dto.TaskPage listTasks(int page, int size) {
    Page<net.tyt.process.model.domain.Task> pageResult =
            taskRepository.findAll(PageRequest.of(page, size,
                    Sort.by("createdAt").descending()));
    List<UUID> ids = pageResult.getContent().stream()
            .map(net.tyt.process.model.domain.Task::getId).toList();
    Map<UUID, net.tyt.process.model.domain.TaskState> latest =
            ids.isEmpty() ? Map.of() : stateRepository.findLatestByTaskIdIn(ids).stream()
                    .collect(Collectors.toMap(
                            s -> s.getTask().getId(),
                            Function.identity()));
    List<dto.TaskEntry> content = pageResult.getContent().stream()
            .map(t -> new dto.TaskEntry(t.toDto(),
                    latest.getOrDefault(t.getId(), /* нарушение инварианта при
                       отсутствии записи */ throw));  // — собранный код см. ниже
    return new dto.TaskPage(content, pageResult.getNumber(), pageResult.getSize(),
            pageResult.getTotalElements(), pageResult.getTotalPages());
}
```

Реальная сборка элемента (без тернарной записи с throw в выражении):

```java
List<dto.TaskEntry> content = new ArrayList<>();
for (net.tyt.process.model.domain.Task t : pageResult.getContent()) {
    net.tyt.process.model.domain.TaskState st = latest.get(t.getId());
    if (st == null) {
        throw new IllegalStateException("Отсутствует состояние задачи: " + t.getId());
    }
    content.add(new dto.TaskEntry(t.toDto(), st.toDto()));
}
```

Публичный метод покрывается unit-тестами (пагинация, 2-запросный доступ,
маппинг, инвариант). `page`/`size` валидируются в контроллере (400) и
нормализуются (size ≤ 100) до вызова сервиса (см. §4.1).

### 6.2 `TaskStateRepository.findLatestByTaskIdIn(Collection<UUID>)`

```java
@Query("""
    select ts from net.tyt.process.model.domain.TaskState ts
    where ts.task.id in :taskIds
      and ts.seq = (select max(ts2.seq) from net.tyt.process.model.domain.TaskState ts2
                    where ts2.task.id = ts.task.id)
    """)
List<TaskState> findLatestByTaskIdIn(@Param("taskIds") Collection<UUID> taskIds);
```

- Одна выборка на всю страницу (нет N+1). Для пустого набора запрос не
  выполняется (`ids.isEmpty() → Map.of()`, §6.1).
- `UNIQUE (task_id, seq)` (ADR-006 TASK-002) гарантирует ровно одну запись на
  задачу (максимум). `IN` с коллекцией ≤ 100 — приемлемо для локального H2.

### 6.3 `TaskController` — эндпоинт списка

```java
@GetMapping
public dto.TaskPage list(@RequestParam(defaultValue = "0") int page,
                         @RequestParam(defaultValue = "20") int size) {
    if (page < 0) { throw new InvalidPaginationException("page"); }        // → 400
    if (size <= 0 || size > 100) {
        if (size > 100) size = 100;                                        // обрезка
        else { throw new InvalidPaginationException("size"); }             // → 400
    }
    return taskService.listTasks(page, size);
}
```

- Конфликтная перегрузка `@GetMapping` без пути на том же `@RequestMapping("/api/v1/tasks")`,
  что и `POST` — корректно (разные методы), `GET /{id}` — отдельный маппинг.
- Некорректный `page`/`size` (нечисловой) → `MethodArgumentTypeMismatchException`
  → 400 через существующий `GlobalExceptionHandler` (TASK-002 §7.3); добавить
  обработку `InvalidPaginationException` → 400 (сообщение «Некорректный параметр
  пагинации») в `GlobalExceptionHandler` (новый exception, пакет `exception/`).
- Существующие эндпоинты 1..5 не меняются.

## 7. process-ui: фронтенд-модуль (Vite + React + TypeScript)

### 7.1 Что происходит с Java-скелетом (решение ADR-002)

`process-ui` перестаёт быть «Java-библиотекой-плейсхолдером» и становится
фронтенд-модулем. По прецеденту TASK-002 (DEC-019.2: `ModuleInfo` удалён как
«лишний» скелет) удаляются:

- `process-ui/src/main/java/net/tyt/process/ui/ModuleInfo.java` — **удаляется**
  (скелет TASK-001, в UI не используется, нигде не referenced);
- `process-ui/src/test/java/net/tyt/process/ui/ModuleInfoTest.java` — **удаляется**
  (вместе с `ModuleInfo`);
- `process-ui/src/main/resources/static/index.html` (плейсхолдер «process-ui») —
  **удаляется**: вместо него `target/classes/static` наполняется сборкой Vite
  (ADR-003). Каталог `src/main/java` и `src/main/resources/static` в модуле
  **исчезают** (не нужны для фронтенда);
- `process-ui/pom.xml` — **удаляется зависимость `spring-boot-starter-test`**
  (Java-тестов в модуле не остаётся; модуль — чистый фронтенд);
  `packaging` остаётся `jar`, `spring-boot-maven-plugin` **не** добавляется
  (модуль не приложение).

> **Сохранение контракта `GET /` (GatewayWebIT):** IT-проверка
> `body.contains("process-ui")` (GatewayWebIT `rootServesUiIndex`) **сохраняется
> без изменений**: Vite-шаблон `process-ui/frontend/index.html` содержит
> `<title>process-ui</title>`, и собранный `dist/index.html` (→ `target/classes/static/index.html`)
> по-прежнему содержит строку `process-ui`. Изменение IT не требуется (ADR-003).

### 7.2 Структура фронтенда (внутри модуля)

```text
process-ui/
├── pom.xml                                   # frontend-maven-plugin + копирование (ADR-003)
├── src/                                      # (Java-исходники удалены)
├── frontend/                                 # Vite + React + TS
│   ├── package.json                           # deps + scripts (build → vite build)
│   ├── package-lock.json                      # фиксируется в git (воспроизводимость, NFR-03)
│   ├── tsconfig.json                          # TS-конфиг
│   ├── tsconfig.node.json                     # конфиг для vite.config.ts
│   ├── vite.config.ts                         # base '/', build.outDir → dist, plugin-react
│   ├── index.html                             # Vite-вход, <title>process-ui</title>, <div id="root">
│   ├── .gitignore                             # node_modules/, dist/
│   └── src/
│       ├── main.tsx                           # ReactDOM.createRoot
│       ├── App.tsx                            # корневой компонент (список + форма + смена состояния)
│       ├── api/tasksApi.ts                    # fetch к /api/v1/tasks (relative, через gateway)
│       ├── types/task.ts                      # типы Task, TaskState, TaskPage, TaskEntry
│       ├── components/
│       │   ├── TaskListView.tsx               # таблица задач + пагинация
│       │   ├── TaskCreateForm.tsx             # POST /api/v1/tasks
│       │   └── StateChangeControl.tsx         # PUT /api/v1/tasks/{id}/state
│       └── styles.css
```

- `base: '/'` (вариант по умолчанию): собранный `index.html` ссылается на
  `/assets/index-<hash>.js`, что корректно при отдаче gateway'ем корня `/`.
- `build.outDir: 'dist'`, `emptyOutDir: true` — чистый вывод в `frontend/dist`.
- **React/TS-версии** (зафиксированы в `package.json`; npm-версия управляется
  `package-lock.json`): `react ^18.3.1`, `react-dom ^18.3.1`, `vite ^5.4.x`,
  `@vitejs/plugin-react ^4.3.x`, `typescript ^5.6.x`, `@types/react ^18.3.x`,
  `@types/react-dom ^18.3.x`.

### 7.3 Поведение UI (DEC-002: просмотр + создание + смена состояния)

Данные — **через gateway**, same-origin (`fetch('/api/v1/tasks?...')`), без
CORS, без hardcoded-порта.

- **Просмотр списка (FR-01):** при загрузке `GET /api/v1/tasks?page=0&size=20`;
  таблица колонок: `name`, `urgency`, `assignee`, `createdAt`, `currentState.state`
  (+ `currentState.startedAt`/`seq` по желанию); пагинация (пред./след., номер
  страницы из `TaskPage`).
- **Создание (POST /api/v1/tasks):** форма `name`, `urgency` (select
  LOW/MEDIUM/HIGH/CRITICAL), `assignee`; после `201` — обновить список
  (перезапросить `page=0`).
- **Смена состояния (PUT /api/v1/tasks/{id}/state):** в строке задачи — поле
  ввода состояния (открытое множество, `state` 1..100) + кнопка; после `200` —
  перезапросить текущую страницу (обновится `currentState`).
- Ошибки API (400/404/500) — отображение сообщения пользователю (вывод в
  простой `error`-блок; без сложной обработки).

### 7.4 Vite dev-сервер (вне scope, но документируется)

Для локальной разработки `frontend/vite.config.ts` может содержать
`server.proxy` (`/api/v1` → `http://localhost:8080`) — **не требуется** для AC,
включается только при ручной разработке. Итоговая рабочая схема — через
gateway (сборка + отдача).

## 8. Сборка фронтенда в рамках Maven-билда (DEC-003, ADR-003)

### 8.1 `process-ui/pom.xml` — frontend-maven-plugin (com.github.eirslett)

```xml
<plugin>
  <groupId>com.github.eirslett</groupId>
  <artifactId>frontend-maven-plugin</artifactId>
  <version>1.15.1</version>
  <configuration>
    <workingDirectory>frontend</workingDirectory>
    <installDirectory>target</installDirectory>   <!-- node/npm в target (gitignore) -->
  </configuration>
  <executions>
    <execution>
      <id>install-node-and-npm</id>
      <goals><goal>install-node-and-npm</goal></goals>
      <configuration>
        <nodeVersion>v22.11.0</nodeVersion>
        <npmVersion>10.9.0</npmVersion>
      </configuration>
    </execution>
    <execution>
      <id>npm-ci</id>
      <goals><goal>npm</goal></goals>
      <configuration><arguments>ci</arguments></configuration>
    </execution>
    <execution>
      <id>npm-build</id>
      <goals><goal>npm</goal></goals>
      <configuration><arguments>run build</arguments></configuration>
    </execution>
  </executions>
</plugin>
```

- `install-node-and-npm` скачивает Node/npm в `target` (не в git) — воспроизводимо
  и не требует локального npm (AC-05, NFR-03); `npm ci` использует
  `package-lock.json` (не `install` — для чистого воспроизведения, `ci`
  зафиксирован в DEC-003: "npm ci/install").
- Все три execution привязаны к фазе `generate-resources` (по умолчанию плагина).
- `installDirectory = target` → каталог `target/node` исключён корневым
  `.gitignore` (`target/`).

### 8.2 Копирование `dist/` → `target/classes/static` (ADR-003)

После `npm run build` бандл (`frontend/dist/*`) копируется в
`target/classes/static` — **maven-resources-plugin** `copy-resources`,
привязанный к той же фазе `generate-resources` **после** frontend-плагина:

```xml
<plugin>
  <groupId>org.apache.maven.plugins</groupId>
  <artifactId>maven-resources-plugin</artifactId>
  <executions>
    <execution>
      <id>copy-frontend-to-classes</id>
      <phase>generate-resources</phase>
      <goals><goal>copy-resources</goal></goals>
      <configuration>
        <outputDirectory>${project.build.outputDirectory}/static</outputDirectory>
        <resources>
          <resource><directory>frontend/dist</directory></resource>
        </resources>
      </configuration>
    </execution>
  </executions>
</plugin>
```

- Важно: оба плагина объявлены в `generate-resources`, frontend-maven-plugin
  **первым** в pom (в пределах одной фазы Maven исполняет execution в порядке
  объявления в POM) — сначала сборка бандла, затем копирование в `static`.
- `outputDirectory = ${project.build.outputDirectory}/static`
  (= `target/classes/static`) — то, что попадает в jar и отдаётся gateway'ем
  (классический classpath static, ADR-004 TASK-001).
- Конфликт со старым `src/main/resources/static/index.html` **снят**: этот
  плейсхолдер удалён (§7.1), а на этапе `process-resources` стандартный
  `resources`-goal копирует оставшиеся ресурсы `src/main/resources` (их нет) —
  конфликтов нет.
- `mvn clean` удаляет `target/`, поэтому никаких «хвостов» предыдущего бандла;
  `emptyOutDir: true` (vite.config) очищает `frontend/dist` при каждой сборке.

### 8.3 Итог сборки

`./mvnw -B verify` из корня: reactor строит `process-ui` (скачивает Node → `npm ci`
→ `npm run build` → копирует в `static`), пакет `process-ui.jar` содержит
`static/index.html` (React-разметка) + `static/assets/index-*.js` (AC-02);
gateway зависит от ui (`compile`) и отдаёт этот бандл на `GET /` (AC-03).

## 9. process-gateway: маршрут и отдача UI (DEC-001)

### 9.1 `application.yml` — маршрут к process-model

```yaml
spring:
  application:
    name: process-gateway
  cloud:
    gateway:
      routes:
        - id: process-model-api
          uri: http://localhost:8081
          predicates:
            - Path=/api/v1/**

server:
  port: 8080

management:
  endpoints:
    web:
      exposure:
        include: health,info
```

- Путь `/api/v1/**` → `http://localhost:8081` (DEC-001). Replaces пустой
  `routes: []` из TASK-001 §11.1.
- Маршрут **не** затрагивает `/` (остаётся статическая отдача ADR-004) и
  `/actuator/**` (остаётся на gateway): они не совпадают с предикатом
  `Path=/api/v1/**`.
- `http://`, а не `lb://`: локальный одиночный сервис, без балансировки/Discovery.
- **Порт 8081 задан конфигурацией** (DEC-001), не захардкожен в коде.
- Это **конфигурация, а не Maven-зависимость**: `process-model` остаётся
  независимым (NFR-05, ADR-002 TASK-001). В `process-gateway/pom.xml` заместь
  зависимости — **ничего не добавляется** (только route в yml).
- Маршрут проксирует все методы (GET/POST/PUT) — покрывает просмотр/создание/
  смену состояния UI.

### 9.2 CORS — подтверждение

CORS-настройки **не нужны** ни в model, ни в gateway:

- UI (браузер) обращается к **same-origin** `GET https://localhost:8080 /`
  и `fetch('/api/v1/tasks')` (относительный путь, тот же origin 8080).
- Запросы `/api/v1/**` попадают в gateway и **проксируются на сервере** в model
  (8081) — браузер никогда не обращается к 8081 напрямую, cross-origin-запроса
  не возникает.
- Соответственно, у `process-model` (MVC) никаких `@CrossOrigin`/CORS-фильтров
  и дополнительной конфигурации **не требуется**. (Если когда-либо UI будет
  открываться с другого origin — например, отдельный dev-сервер Vite без
  proxy — тогда придётся включить proxy или CORS; это вне scope, ATD-004.)

## 10. Конфигурация и секреты

- Новых секретов нет (NFR-04). Маршрут и параметры — в `application.yml`,
  без секретов.
- `process-model`: конфигурация **не меняется** (порт 8081, файловый H2,
  `ddl-auto=update`, `process-model.task.initial-state` — TASK-002 §10).
- `process-ui`: Node/npm ставятся в `target/` (не git); `package-lock.json`
  коммитится; секретов нет.
- Gateway: добавляется маршрут (без секретов).

## 11. Наблюдаемость

- `process-gateway`: `/actuator/health`, `/actuator/info` (без изменений, TASK-001 §17).
- `process-model`: `/actuator/health`, `/actuator/info` (без изменений, TASK-002 §12).
- Логи: стандартный Logback; в логи — только id/коды, без PII (как TASK-002 §11).
- Фронтенд: метрики/трейсинг клиентской части — вне scope.

## 12. Нефункциональные требования — как достигаются

| NFR | Механизм |
|---|---|
| NFR-01 (`./mvnw -B verify` — BUILD SUCCESS, включая фронтенд-сборку) | §8 (frontend-maven-plugin + копирование в static) + `./mvnw -B verify` (корневой, T-X). |
| NFR-02 (Java 21, Boot 4.2.0) | наследуется от `process-parent`, версии не указываются. |
| NFR-03 (сборка фронтенда воспроизводима в окружении Maven) | `install-node-and-npm` + `npm ci` (по `package-lock.json`) + `npm run build` в рамках Maven (AC-05); Node в `target` (не git). |
| NFR-04 (нет секретов/реальных данных) | секретов нет; UI — только контракт/тестовые данные. |
| NFR-05 (схема зависимостей: gateway → ui; model независим) | §3: маршрут — конфигурация, а не Maven-зависимость (ADR-004); `process-model` независим. |

## 13. Требования к тестам

### 13.1 Unit-тесты (разработчик, surefire, без `*IT`, без Spring-контекста)

- **process-model — `service/TaskServiceTest`** (расширение существующего,
  Mockito + AssertJ, фиксированный `Clock`):
  - `listTasks`: пагинация — `findAll(PageRequest)` вызывается с правильными
    `page`/`size`/сортировкой; пустая страница → `TaskPage` с `content=[]`;
    строки — `TaskEntry(task, currentState)` с корректным `currentState`
    (запись `max(seq)`); ровно **2** обращения к репозиторию (нет N+1);
    инвариант: у задачи без состояния → `IllegalStateException`.

### 13.2 Контракт для IT-тестов (зона тестировщика, failsafe, `*IT.java`)

Механика — как в TASK-002 §14.2 (файловый H2 в `@TempDir`, `@SpringBootTest`
RANDOM_PORT, MockMvc/TestRestClient на усмотрение тестировщика).

- **process-model — `TaskListIT`** (или расширение существующего):
  - `GET /api/v1/tasks` (без параметров) → `200`, `TaskPage` с `size=20`,
    `page=0`, `content` — массив, где каждый элемент — `task` + `currentState`;
  - после создания задач и `PUT .../state` — `currentState` элемента = последняя
    запись (`max(seq)`); `totalElements`/`totalPages` корректны;
  - `GET /api/v1/tasks?page=1&size=2` → вторая страница из 2 элементов;
  - `GET /api/v1/tasks?size=101` → `size` обрезан до 100; `size=0` → `400`;
    `page=-1` → `400`; `page=abc` → `400`.
- **process-gateway — `GatewayWebIT`** (существующий, **без изменений**):
  `GET /` → `200`, `text/html`, тело содержит `process-ui` (собранный
  React-бандл сохраняет эту строку, §7.1/ADR-003). Дополнительно (опционально,
  на усмотрение тестировщика) проверка маршрута: при поднятом `process-model`
  `GET /api/v1/tasks` через gateway → `200`. Для проверки маршрута заглушку
  model можно поднять на 8081 или использовать `TestRestClient` к запущенному
  model в том же контексте — на усмотрение тестировщика (маршрутизация —
  конфигурация, покрывается при наличии model).

## 14. Трассировка требований

| Требование | Где в дизайне | Задачи |
|---|---|---|
| FR-01 (React/TS UI — список задач) | §7 | T-A, T-B |
| FR-02 (npm-сборка в Maven, упаковка в jar) | §8 | T-A, T-B |
| FR-03 (gateway отдаёт UI на `GET /`) | §9.1, §8 | T-A |
| FR-04 (данные списка — из model через gateway) | §6, §9 | T-A, T-B |
| NFR-01..NFR-05 | §12 | T-B, T-D |
| AC-01 (`./mvnw -B verify` BUILD SUCCESS) | §12 | T-D |
| AC-02 (jar ui — собранные статические ресурсы) | §8.2–8.3 | T-B |
| AC-03 (`GET /` → 200, text/html, React-разметка) | §7.1, §8, §9 | T-B, T-D (IT — тестировщик) |
| AC-04 (UI отображает список задач) | §7.3 | T-B |
| AC-05 (сборка без ручного npm) | §8.1 | T-B |

## 15. ADR

| ADR | Тема |
|---|---|
| ADR-001 | Список задач с пагинацией в process-model: Spring Data Pageable + JPQL «текущее состояние по набору» (без N+1); кастомный `TaskPage` вместо сериализации Spring `Page` |
| ADR-002 | process-ui — фронтенд-модуль: удаление Java-скелета (ModuleInfo/ModuleInfoTest/placeholder index.html/spring-boot-starter-test), стек Vite+React+TS |
| ADR-003 | Сборка фронтенда в Maven через frontend-maven-plugin + копирование `dist` → `target/classes/static`; сохранение контракта `GET /` (строка `process-ui`) |
| ADR-004 | Маршрут gateway `/api/v1/** → http://localhost:8081` — конфигурация, без Maven-зависимости; CORS не требуется (same-origin) |

## 16. Риски и снижение

| Риск | Влияние | Снижение |
|---|---|---|
| Сборка требует скачивания Node/npm из сети (`install-node-and-npm`) | Первый `./mvnw -B verify` на чистой машине в оффлайне/CI без доступа к npm-репо упадёт (NFR-01) | Зафиксировано как требование окружения; `package-lock.json` + `npm ci` (воспроизводимость); при ограниченном доступе к сети Node ставится в `target` (не git), повторимо; при блокировке — вопрос менеджеру (не «чинить молча»). |
| Spring Boot 4.x / Jackson 3: сериализация кастомного `TaskPage` (records) в JSON | Мелкие расхождения формата | Records + Jackson 3 из Boot 4 (годятся без аннотаций); IT проверяет контракт по полям, не по строке. |
| frontend-maven-plugin и `maven-resources-plugin` в одной фазе `generate-resources` — порядок | Риск копирования до сборки (в `static` попадёт старый/пустой бандл) | Порядок executions в пределах фазы = порядок объявления в pom (frontend первым); `emptyOutDir: true` (vite); `mvn clean` очищает `target`. При аномалии — вопрос менеджеру. |
| `GET /api/v1/tasks` без параметров и `POST` на одном `@RequestMapping` — перегрузка | Конфликт маппинга | Разные HTTP-методы → Spring MVC корректно разводит; только `@GetMapping` без пути + существующий `@PostMapping`. |
| JPQL-запрос «последнее состояние по набору» (вложенный `max` в `where`) — производительность/корректность | Ошибочное «текущее» состояние | `UNIQUE (task_id, seq)` гарантирует единственность `max(seq)`; страница ≤ 100; для локального H2 приемлемо. При проблемах — оптимизация (окно/lateral) — будущее решение, не «молча». |
| Удаление `ModuleInfo`/placeholder может «сломать» связанные ожидания | Ошибки импорта/сборки, если что-то ссылалось | `grep` по `src/**` подтверждает отсутствие ссылок (ModuleInfo не использовался); аналогия DEC-019.2 TASK-002. |
| Маршрут gateway `/api/v1/**` проксирует все методы; возможна случайная маршрутизация чужих путей | Отклонение от конфигурации | Предикат строго `Path=/api/v1/**`; `/` и `/actuator/**` не затрагиваются (проверено в §9.1). |
