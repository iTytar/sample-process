# План тестирования — TASK-004, round-01 (тестировщик)

- Роль: tester
- Шаг: 03-testing, раунд 01
- Основа: `00-intake/requirements.md` (FR/NFR, AC-01..05),
  `00-intake/decisions.md` (DEC-001..010), `01-architecture/design.md`
  (§4–§9, §13.2), `01-architecture/adr/ADR-001..004`,
  `01-architecture/review.md` (APPROVED), `02-development/round-01/changes.md`.
- Реализация: ревью round-01 = **APPROVED**.

## Окружение тестирования

| Параметр | Значение |
|---|---|
| Workdir | `artifacts/TASK-004/03-testing/round-01` |
| Команды (из корня репо) | `./mvnw -B verify` |
| JDK | `java 25.0.3` (проект собирается с `release 21`, `java.version=21`) |
| Maven wrapper | `apache-maven 3.9.16` |
| Сеть | доступна (Node/npm скачиваются `install-node-and-npm`) |
| СБД (process-model IT) | файловый H2 в `@TempDir` (не `./data/h2`, не in-memory) |
| Клиент (model IT) | JDK HttpClient (Spring Boot 4.2.0: `TestRestTemplate` удалён — прецедент TASK-002) |
| Клиент (gateway IT) | `WebTestClient` с ручной привязкой к `@LocalServerPort` (прецедент TASK-001) |

## Матрица AC ↔ тесты (см. design §13.2, tasks.md)

| AC | Критерий | Тест(ы) | Тип | Что проверяем |
|---|---|---|---|---|
| AC-01 | `./mvnw -B verify` — BUILD SUCCESS | корневой `./mvnw -B verify` | сборка | полная сборка 4 модулей + фронтенд-сборка `process-ui`; surefire (unit) + failsafe (IT) |
| AC-02 | jar `process-ui` содержит `static/index.html` + `static/assets/*` | `jar tf process-ui-*.jar` | сборка/артефакт | наличие `static/index.html`, `static/assets/index-*.js`, `static/assets/index-*.css` |
| AC-03 | `GET /` через gateway → 200, text/html, тело содержит `process-ui` | `GatewayWebIT.rootServesUiIndex` | интеграция (gateway) | `GET /` → 200, `text/html`, тело содержит `process-ui` (существующий IT, **без изменений**) |
| AC-04 | UI отображает список задач | `grep` собранного бандла + `TaskListIT` | сборка/артефакт + интеграция (model) | в `static/assets/index-*.js` присутствуют колонки списка (Название/Срочность/Исполнитель/Создана/Состояние/Задачи) и вызов `/api/v1/tasks`; `TaskListIT` подтверждает контракт данных списка |
| AC-05 | сборка без ручного `npm install` | `process-ui/pom.xml` + `./mvnw -B verify` | сборка | `frontend-maven-plugin`: `install-node-and-npm` → `npm ci` → `npm run build` в фазе `generate-resources`; ни один шаг не требует ручного npm |

### Дополнительно: контракт `GET /api/v1/tasks` (design §13.2, ADR-001)

Новый IT `process-model/src/test/java/net/tyt/process/model/TaskListIT.java`:

| Кейс | Проверка |
|---|---|
| без параметров | 200, `size=20`, `page=0`, `content` — массив «task + currentState» |
| `currentState = max(seq)` | после создания и `PUT .../state` ×2 → элемент списка имеет `currentState` с `seq=3` и последним state |
| `currentState` новой задачи | `seq=1`, `state=СОЗДАНА` |
| `totalElements`/`totalPages` | растут на число созданных задач; `totalPages=ceil(total/size)` |
| `page=1&size=2` | вторая страница из 2 элементов в порядке `createdAt DESC` |
| `size=101` | 200, фактический `size` обрезан до 100 |
| `size=0` | 400 «Некорректный параметр пагинации» |
| `page=-1` | 400 |
| `page=abc` | 400 (нечисловой) |
| `size=abc` | 400 (нечисловой) |
| защита окружения | файловый H2 в `@TempDir`, не `./data/h2`, не `mem:` |

## Зоны записи (соблюдены)

- Записано: `process-model/src/test/java/**/TaskListIT.java`,
  `artifacts/TASK-004/03-testing/round-01/**`.
- Не менялось: `src/main/**`, `pom.xml` (surefire+failsafe уже настроены в
  корневом `process-parent`, вопрос менеджеру не требуется), клиентские
  unit-тесты (`*Test.java`), `*IT.java` других модулей в этой задаче
  (GatewayWebIT — только подтверждён зелёным, не изменялся).
