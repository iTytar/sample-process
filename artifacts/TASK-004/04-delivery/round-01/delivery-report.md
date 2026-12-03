# Отчёт о сдаче — TASK-004, round-01 (менеджер)

- Шаг: 04-delivery, раунд 01
- Дата: 2026-12-03
- Вердикт: **ACCEPTED_BY_USER** (задача принята пользователем, итерация 1/3)
- Статус сборки: **BUILD SUCCESS** (`./mvnw -B verify`, подтверждено тестировщиком)
- Ревью архитектуры: **APPROVED**
- Интеграционное тестирование: **PASS** (AC 5/5, дефектов 0)

## Что реализовано

Задача — UI-интерфейс списка задач в `process-ui` (TypeScript/React/npm),
сборка в Maven-jar, включаемый в зависимость `process-gateway`; gateway
запускается и отдаёт UI на рутовой странице `GET /`. Реализован полный
сквозной сценарий.

### 1. process-model — эндпоинт списка задач с пагинацией (DEC-001, DEC-004)

- **Новый `GET /api/v1/tasks?page=..&size=..`** — список задач с пагинацией.
- Каждый элемент страницы = **задача + текущее состояние** (`dto.TaskEntry`
  → `dto.TaskPage` как кастомный DTO, не сериализация Spring `Page`, ADR-001).
- Пагинация — Spring Data `Pageable` (`createdAt DESC`), **без N+1**: два
  запроса к БД (`findAll(PageRequest)` + один JPQL `findLatestByTaskIdIn`).
- Валидация: `size` 1..100 (101→100, ≤0→400), `page<0`→400, нечисловое→400.
- Инвариант «начальная запись СОЗДАНА» сохранён; отсутствие состояния → 500.
- **Существующие эндпоинты 1..5 не изменены** (контракт TASK-002).

### 2. process-ui — фронтенд-модуль (Vite + React + TypeScript) (DEC-002, DEC-003, DEC-005)

- Превращён из Java-скелета в **чистый фронтенд-модуль**: удалены `ModuleInfo`,
  `ModuleInfoTest`, placeholder `index.html`, `spring-boot-starter-test`.
- UI реализует **просмотр** списка (таблица: название, срочность, исполнитель,
  дата создания, состояние) + пагинацию; **создание** задачи (POST) и
  **смену состояния** (PUT) — DEC-002.
- Обращения к API — **relative** (`/api/v1/tasks`), через gateway, без CORS.
- Сборка — `frontend-maven-plugin` (`npm ci` + `npm run build`) в рамках
  Maven-билда + `maven-resources-plugin` копирование `dist → target/classes/static`;
  `package-lock.json` в git (воспроизводимость, AC-05).

### 3. process-gateway — маршрут и отдача UI (DEC-001)

- Маршрут **`/api/v1/** → http://localhost:8081`** в `application.yml`
  (конфигурация, **без Maven-зависимости** на `process-model` — модуль остаётся
  независимым, ADR-004).
- `GET /` продолжает отдавать собранный React-бандл (контракт «process-ui»
  сохранён через `<title>` в Vite-шаблоне, `GatewayWebIT` не изменён).

## Как запустить и использовать

Сборка (из корня репозитория):
```bash
./mvnw -B verify
```

Локальный сквозной запуск:
1. Запустить data-сервис: `./mvnw -pl process-model spring-boot:run` (порт 8081,
   файловый H2 в `process-model/data/`).
2. Запустить gateway: `./mvnw -pl process-gateway spring-boot:run` (порт 8080).
3. Открыть в браузере `http://localhost:8080` — UI списка задач.
4. UI создаёт/просматривает/меняет состояние задач через gateway
   (маршрут `/api/v1/** → process-model:8081`), без CORS.

## Подтверждение критериев приёмки

| AC | Требование | Как подтверждено |
|---|---|---|
| AC-01 | `./mvnw -B verify` → BUILD SUCCESS | ✅ тестировщик (реактор 5 модулей, BUILD SUCCESS) |
| AC-02 | jar `process-ui` содержит `static/index.html` + `static/assets/*` | ✅ `jar tf` — собранный бандл |
| AC-03 | `GET /` через gateway → 200, text/html, содержит `process-ui` | ✅ `GatewayWebIT` (2 теста) |
| AC-04 | UI отображает список задач | ✅ разметка бандла + контракт данных `TaskListIT` (12 тестов) |
| AC-05 | сборка без ручного npm | ✅ `frontend-maven-plugin` + `npm ci` внутри verify |

Интеграционные тесты: `TaskApiIT` 21, `TaskListIT` 12, `PersistenceIT` 1,
`GatewayWebIT` 2 — **все зелёные**. Unit-тесты: 29 (18 `TaskServiceTest`).

## Известные ограничения

1. **Сквозной маршрут gateway → model end-to-end не тестировался** в авто-тестах
   (требует запущенного `process-model` на 8081). Маршрутизация — конфигурация,
   подтверждена структурно; контракт `GET /` подтверждён `GatewayWebIT`.
   Полный сквозной прогон — при ручном запуске (см. выше).
2. **AC-04 подтверждён сборкой бандла + контрактом данных**, а не браузерным
   E2E (по дизайну §13.2 E2E «по желанию»).
3. Сборка требует доступа к npm/Node-репозиториям (скачивание Node/npm в `target/`).

## Сдача пользователю

Задача просит подтверждение: **принять** (перейти к ACCEPTANCE) или **замечания**
(полный цикл доработок: DEVELOPMENT → REVIEW → TESTING → DELIVERY, лимит 3 итерации).
