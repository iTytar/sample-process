# Отчёт тестирования — TASK-004, round-01 (тестировщик)

- Роль: tester
- Шаг: 03-testing, раунд 01
- Дата: 2026-12-03
- Вердикт: **PASS**
- Покрытие AC: **5/5**
- Открытых defect: **0** (blocker=0, major=0, minor=0)
- Открытых вопросов менеджеру: **0**

## Окружение

| Параметр | Значение |
|---|---|
| JDK | `java 25.0.3` (сборка с `release 21`) |
| Maven | wrapper `apache-maven 3.9.16` (`./mvnw`) |
| Сеть | доступна (Node/npm во время Maven-билда) |
| БД IT | файловый H2 в `@TempDir` (`TaskApiIT`, `TaskListIT`), не `./data/h2` |
| Клиент model | JDK HttpClient + Jackson 3 (`JsonNode`) |
| Клиент gateway | `WebTestClient` (ручная привязка к `@LocalServerPort`) |

## Команды и результаты

### 1. Полная сборка — AC-01
```bash
./mvnw -B verify      # из корня репо
```
→ **`BUILD SUCCESS`** (время 01:19). Реактор:
```
process-parent .... SUCCESS [  0.150 s]
process-ui ....... SUCCESS [  5.878 s]
process-gateway .. SUCCESS [ 19.085 s]
process-model .... SUCCESS [ 20.985 s]
process-engine ... SUCCESS [ 33.153 s]
BUILD SUCCESS
```
Включает: `process-ui` (frontend-плагин: `install-node-and-npm` → `npm ci` →
`npm run build` → копирование в `static`), surefire (unit) и failsafe (`*IT`).
Итоги failsafe:
```
process-model  PersistenceIT  Tests run: 1,  Failures: 0, Errors: 0
process-model  TaskApiIT      Tests run: 21, Failures: 0, Errors: 0
process-model  TaskListIT     Tests run: 12, Failures: 0, Errors: 0   ← новый
process-gateway GatewayWebIT  Tests run: 2,  Failures: 0, Errors: 0
```

### 2. jar `process-ui` — статические ресурсы (AC-02)
```bash
jar tf process-ui/target/process-ui-0.0.1-SNAPSHOT.jar | grep static
```
→
```
static/
static/assets/
static/index.html                     ← <title>process-ui</title>, <div id="root">
static/assets/index-CcXYZjH0.js         (148231 байт)
static/assets/index-BwkVbu59.css        (942 байта)
```
`target/classes/static/index.html` содержит `<title>process-ui</title>` и
`<div id="root">`; ссылки на `/assets/index-CcXYZjH0.js`, `/assets/index-BwkVbu59.css`.

### 3. `GET /` через gateway — AC-03
`GatewayWebIT` (существующий, **без изменений**):
```
net.tyt.process.gateway.GatewayWebIT: Tests run: 2, Failures: 0, Errors: 0
```
`rootServesUiIndex()`: `GET /` → 200, `text/html`, тело содержит `process-ui` — ✅
(`actuatorHealthIsUp()` также зелёный).

### 4. UI отображает список задач — AC-04
Проверить рендеринг списка без запуска браузера (E2E затратен; способ —
сборка/контракт, обозначен в design §13.2/tasks.md). Собранный бандл
`process-ui/target/classes/static/assets/index-CcXYZjH0.js` содержит разметку
списка и обращение к API:
```
grep -o "Название|Срочность|Исполнитель|Создана|Состояние|Задачи|Создать|Сменить состояние" index-*.js
→ Задачи (2), Исполнитель (2), Название (2), Состояние (3), Срочность (2),
  Создана (1), Создать (1), Сменить состояние (1)
grep -c "/api/v1/tasks" index-*.js
→ 1   (вызов listTasks → GET /api/v1/tasks present)
```
Контракт данных списка (элемент `task + currentState`, пагинация) подтверждён
интеграционным `TaskListIT` (12 тестов) против реального API `process-model`.

### 5. Сборка без ручного npm — AC-05
`process-ui/pom.xml` — `com.github.eirslett:frontend-maven-plugin:1.15.1`, три
execution в фазе `generate-resources`: `install-node-and-npm` (Node v22.11.0,
npm 10.9.0, `installDirectory=target`) → `npm` `ci` → `npm` `run build`;
затем `maven-resources-plugin` `copy-resources` копирует `frontend/dist` →
`target/classes/static`. В процессе `./mvnw -B verify` **ни одной ручной
npm-команды не выполнялось** — всё внутри Maven-билда. Сборка успешна без
локального `npm install` (Node/npm ставятся в `target/`, не в git). ✅

### 6. Контракт `GET /api/v1/tasks` (design §13.2, ADR-001) — TaskListIT
Новый `TaskListIT` (12 тестов, все зелёные, время 0.824 c):
| Кейс | Результат |
|---|---|
| без параметров → 200, `size=20`, `page=0`, `content` = массив `task+currentState` | ✅ |
| `currentState` = `max(seq)` после `PUT .../state` ×2 (`seq=3`) | ✅ |
| `currentState` новой задачи = `СОЗДАНА`, `seq=1` | ✅ |
| `totalElements`/`totalPages` растут на число созданных | ✅ |
| `page=1&size=2` → вторая страница из 2 элементов (`createdAt DESC`) | ✅ |
| `size=101` → 200, фактический `size` обрезан до 100 | ✅ |
| `size=0` → 400 «Некорректный параметр пагинации» | ✅ |
| `page=-1` → 400 | ✅ |
| `page=abc` → 400 | ✅ |
| `size=abc` → 400 | ✅ |
| защита окружения: файловый H2 в `@TempDir`, не `./data/h2`, не `mem:` | ✅ |

## Матрица покрытия критериев приёмки

| AC | Проверка | Результат |
|---|---|---|
| AC-01 | `./mvnw -B verify` → BUILD SUCCESS | ✅ |
| AC-02 | jar `process-ui` содержит `static/index.html` + `static/assets/*` | ✅ |
| AC-03 | `GET /` через gateway → 200, text/html, содержит `process-ui` | ✅ (GatewayWebIT) |
| AC-04 | UI отображает список задач (разметка бандла + контракт данных) | ✅ |
| AC-05 | сборка без ручного npm (frontend-maven-plugin, `npm ci` в verify) | ✅ |

## Выход: подтверждённые данные

- `TaskListIT` выполняется в `mvn verify` (failsafe настроен в корневом
  `process-parent` — surefire исключает `*IT`, failsafe включает `*IT`).
- Существующие эндпоинты 1..5 `process-model` не изменены (`TaskApiIT` — 21
  тест, зелёный).
- Ни одно изменение `src/main/**`, `pom.xml`, unit-тестов (`*Test.java`) не
  вносилось (зона тестировщика).

## Ограничения / замечания

1. **Сквозной маршрут gateway → model не тестировался end-to-end.** Проверка
   `GET /api/v1/tasks` через gateway (design §13.2, опционально) требует
   запущенного `process-model` на 8081. Маршрутизация — **конфигурация**
   (`application.yml`): маршрут `process-model-api` `/api/v1/** →
   http://localhost:8081` объявлен и не затрагивает `/` и `/actuator/**`.
   Контракт `GET /` (AC-03) подтверждён `GatewayWebIT`. Полный сквозной
   прогон (UI → gateway → model) зафиксирован как ограничение и может быть
   подтверждён отдельным IT при наличии запущенной инфраструктуры.
2. **AC-04 — проверка сборкой/контрактом, а не браузерным E2E.** Рендеринг
   списка подтверждается наличием разметки колонок и вызова `/api/v1/tasks`
   в собранном бандле + интеграционным контрактом данных. Полноценный E2E
   (запуск браузера, реальный gateway+model) затратен и в design обозначен
   как «по желанию»; вариант принят (см. `questions-to-manager.md` — не
   блокирует).

## Вердикт

**PASS** — все AC-01..AC-05 подтверждены, открытых `blocker`/`major`/`minor`
дефектов нет, покрытие 5/5. Интеграционные тесты зелёные, артефакты
сохранены.
