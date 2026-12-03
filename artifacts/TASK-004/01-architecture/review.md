# Архитектурное ревью — TASK-004, round-01 (ARCHITECTURE_REVIEW)

- Роль: architect
- Шаг: ARCHITECTURE_REVIEW, раунд 01
- Дата: 2026-12-03
- Основа: `00-intake/requirements.md`, `00-intake/decisions.md` (DEC-001..009),
  `01-architecture/design.md`, `01-architecture/adr/ADR-001..004`,
  `01-architecture/tasks.md`, `01-architecture/approval.md`,
  `02-development/round-01/{changes,plan,self-check}.md`
- Проверяемое: реализация round-01 (process-model список, process-ui фронтенд,
  process-gateway маршрут)

---

## 1. Вердикт

**APPROVED.** Реализация соответствует `design.md` и `ADR-001..004` по всем
контрактным и архитектурным пунктам. Существующие эндпоинты 1..5 не изменены,
схема зависимостей не нарушена, «скрытых обходов» не выявлено.

Обнаружены два **неблокирующих** замечания (см. §2), которые не являются
нарушениями FR/NFR/AC и не требуют переделки.

## 2. Замечания (неблокирующие)

### NB-01: Сообщение при нечисловом `page`/`size` (косметика контракта)

- Файл: `process-model/src/main/java/net/tyt/process/model/exception/GlobalExceptionHandler.java:52-55`
- Что: нечисловое значение `page`/`size` (`abc`) → `MethodArgumentTypeMismatchException`
  → существующий обработчик `handleTypeMismatch` возвращает сообщение
  **«Некорректный идентификатор задачи»**.
- Расхождение с design.md: §4.1 предусматривает для нечислового входа сообщение
  **«Некорректный параметр пагинации»**, тогда как §6.3 предписывает «штатный 400»
  через существующий `GlobalExceptionHandler` (TASK-002 §7.3), который даёт
  «Некорректный идентификатор задачи». Дизайн внутренне противоречив; реализация
  следует ветке §6.3 (что зафиксировано в `self-check.md` §«Отклонения»).
- Оценка: HTTP-код `400` соблюдён (контракт §4.1/§13.2 требует только `400`),
  сообщение не входит в AC. **Не блокирует.** Вынесено в вопрос Q-ARCH-03 для
  уточнения контракта сообщения (не блокирующий).

### NB-02: Размещение смены состояния в UI (отклонение от §7.3, косметика)

- Файл: `process-ui/frontend/src/App.tsx:66-82`
- Что: `StateChangeControl` рендерится **отдельным блоком** «Сменить состояние»
  ниже таблицы (по одному на элемент `page.content`), а не внутри строки таблицы,
  как буквально сформулировано в design.md §7.3 («в строке задачи — поле ввода»).
- Оценка: функционально смена состояния по каждой задаче реализована (PUT + перезапрос
  текущей страницы), контракт AC-04 не нарушен; это визуальная компоновка, вне AC.
  **Не блокирует.** Отмечено как наблюдение (правка дизайна/UI по желанию менеджера).

## 3. Что проверено и результат

| № | Проверка | Ожидание | Факт | Статус |
|---|---|---|---|---|
| 1 | Контракт `GET /api/v1/tasks?page&size` (design §4.1–4.2) | `200` + `TaskPage` (`content/page/size/totalElements/totalPages`), элемент — «task + currentState» | `TaskController.list` (§6.3) возвращает `dto.TaskPage`; `TaskPage`/`TaskEntry` — records с полями §4.2 | СООТВ. |
| 2 | Валидация/нормализация `page`/`size` (§4.1) | default 0/20; `page<0`→400; `size<=0`→400; `size>100`→100; нечисловое→400 | `TaskController.java:58-72`: дефолты заданы, `page<0`→`InvalidPaginationException`, `size<=0`→400, `size>100`→100; нечисловое → `MethodArgumentTypeMismatchException`→400 | СООТВ. |
| 3 | Без N+1 (§4.3) | ровно 2 запроса, без цикла по репозиторию | `TaskService.listTasks` (142-164): `findAll(PageRequest)` + один `findLatestByTaskIdIn`; `ids.isEmpty()→Map.of()` (запрос не выполняется) | СООТВ. |
| 4 | Инвариант «СОЗДАНА» (§4.4) | отсутствие записи → `IllegalStateException`→500 | `TaskService.java:157-159` бросает `IllegalStateException` | СООТВ. |
| 5 | ADR-001: кастомный `TaskPage` вместо Spring `Page` | сериализация своего DTO, не Spring `Page` | `dto/TaskPage`, `dto/TaskEntry`; Spring `Page` используется только внутри сервиса для `totalElements/totalPages` | СООТВ. |
| 6 | ADR-001: JPQL «последнее состояние по набору» (§6.2) | вложенный `max(seq)` без N+1 | `TaskStateRepository.findLatestByTaskIdIn` (32-39): `seq = (select max...)` | СООТВ. |
| 7 | ADR-002: скелет process-ui удалён | нет `ModuleInfo`/`ModuleInfoTest`/placeholder; нет `spring-boot-starter-test`; модуль — чистый фронтенд | `process-ui/src/**` отсутствует (glob=0); `process-ui/pom.xml` без `spring-boot-starter-test` | СООТВ. |
| 8 | ADR-003: frontend-maven-plugin + maven-resources-plugin, порядок | frontend **первым**, resources вторым; вывод в `target/classes/static`; title `process-ui`; без spring-boot-maven-plugin | `process-ui/pom.xml`: frontend-maven-plugin (27-65) перед maven-resources-plugin (70-90); phase `generate-resources`; output `${build.outputDirectory}/static`; `spring-boot` plugin отсутствует | СООТВ. |
| 9 | ADR-003: контракт `GET /` («process-ui») | строка `process-ui` сохраняется (title) | `process-ui/frontend/index.html:6` — `<title>process-ui</title>`; `<div id="root">`; самочек: `target/classes/static/index.html` содержит `process-ui` | СООТВ. |
| 10 | ADR-003: `vite.config.ts` | `base:'/'`, `outDir:'dist'`, `emptyOutDir:true`, plugin-react | `vite.config.ts:8-13` | СООТВ. |
| 11 | ADR-004: маршрут gateway `/api/v1/**→8081` | конфигурация, без Maven-зависимости; `/` и `/actuator` не затронуты | `application.yml:7-11` — маршрут `process-model-api`; `pom.xml` gateway без зависимостей на model | СООТВ. |
| 12 | Схема модулей: gateway→ui единственная зависимость | process-model независим | `process-gateway/pom.xml:20-39` — только `process-ui` (в `net.tyt.process`); `process-model/pom.xml` — без `net.tyt.process`-зависимостей | СООТВ. |
| 13 | Правила стека | DI конструктором; транзакции на сервисе; DTO-слои; ошибки через `@ControllerAdvice` | `TaskService`/`TaskController` — конструкторная инъекция; `@Transactional(readOnly=true)` на `listTasks`; `dto.*` пакет; `GlobalExceptionHandler` — `@RestControllerAdvice` | СООТВ. |
| 14 | Unit-тесты `listTasks` (§13.1, T-05) | пагинация/сорт, пустая страница, маппинг `max(seq)`, ровно 2 обращения, инвариант | `TaskServiceTest.java:359-451` — 3 теста: `listTasksUsesPagingSortAndOneStateLookup`, `listTasksEmptyPageSkipsStateLookup`, `listTasksThrowsWhenTaskHasNoState`; `verify(...findLatestByTaskIdIn)` + `verifyNoMoreInteractions` (нет N+1) | СООТВ. |
| 15 | Существующие эндпоинты 1..5 не изменены | контракт TASK-002 сохраняется | `TaskController`: POST create, GET `/{id}`, GET `/{id}/history`, GET `/{id}/state`, PUT `/{id}/state` без изменений; добавлен только `@GetMapping` (без пути) | СООТВ. |
| 16 | Нет скрытых обходов | секреты отсутствуют; проверки не ослаблены | секретов нет (маршрут/конфиг без секретов); валидация `size`/`page` не ослаблена | СООТВ. |
| 17 | `process-ui` не приложение | `packaging jar`, без `spring-boot-maven-plugin` | `process-ui/pom.xml:15` — `jar`; plugin не добавлен | СООТВ. |
| 18 | Междоменных/CORS не требуется | same-origin через gateway | `tasksApi.ts:12` — `const TASKS_URL = '/api/v1/tasks'` (relative); без hardcoded-порта/CORS | СООТВ. |

## 4. Подтверждение/отклонение соответствия по пунктам задания

- **Контракт** `GET /api/v1/tasks?page&size` (`TaskPage`/`TaskEntry`, пагинация,
  валидация `size`/`page`, без N+1, инвариант) — **соответствует** (пп. 1-4).
- **ADR-001** (кастомный `TaskPage` вместо Spring `Page`; 2 запроса) — **соответствует** (пп. 5-6).
- **ADR-002** (скелет process-ui удалён; чистый фронтенд) — **соответствует** (п. 7).
- **ADR-003** (frontend-maven-plugin + maven-resources-plugin, порядок executions,
  вывод в `target/classes/static`, контракт «process-ui», без spring-boot-maven-plugin) — **соответствует** (пп. 8-10, 17).
- **ADR-004** (маршрут `/api/v1/**→8081`, конфигурация, pom не изменён,
  Maven-зависимости не нарушены, process-model независим) — **соответствует** (пп. 11-12).
- **Схема модулей** (gateway→ui единственная межмодульная зависимость) — **соответствует** (п. 12).
- **Правила стека** (конструкторный DI, транзакции на сервисе, DTO-слои,
  ошибки через `@ControllerAdvice`) — **соответствует** (п. 13).
- **Unit-тесты** `TaskServiceTest.listTasks` (пагинация/маппинг/инвариант) — **соответствует** (п. 14).
- **Скрытые обходы** (секреты/ослабленные проверки) — **не выявлено** (п. 16).
- **Эндпоинты 1..5 process-model не изменены** — **соответствует** (п. 15).

## 5. Процессные наблюдения (не блокируют)

- `self-check.md` фиксирует обход ограничения permissions: файлы
  `process-ui/frontend/**` созданы через `shell` (heredoc) из-за блокировки
  `write`/`edit`. Это уже закрыто решением DEC-009. На соответствие дизайну/коду
  не влияет; файлы корректны, `node_modules`/`dist`/`target` в git не попадают
  (`.gitignore` покрывает их).
- `package-lock.json` сгенерирован системным npm `10.8.2`, сборка — npm `10.9.0`;
  `npm ci` прошёл (lockfileVersion 3 совместим). Не блокирует.
- `node_modules/` и `frontend/dist/` присутствуют в рабочем дереве как результат
  сборки (npm ci / vite build), но исключены `process-ui/frontend/.gitignore`
  (`node_modules/`, `dist/`). Не артефакт ревью.

## 6. Итог

- Внутренних несоответствий дизайну/ADR, требующих переделки, **не обнаружено**.
- Дизайн задним числом не менялся. Реализация соответствует всем FR/NFR/AC,
  которые проверяемы на этом шаге (полная верификация AC-01/AC-03 — на шаге TESTING).
- Вердикт: **APPROVED**.
