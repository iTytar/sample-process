# Отчёт о сдаче: TASK-002 (DELIVERY, round-02)

- Роль: manager
- Дата: 2026-12-01
- Статус: **ОЖИДАЕТ ОТВЕТА ПОЛЬЗОВАТЕЛЯ**
- Итерация сдачи: 1/3

## Что реализовано

Сервис `process-model` — самостоятельное Spring Boot-приложение (порт 8081):

- сущность **Task**: название, срочность (LOW/MEDIUM/HIGH/CRITICAL), исполнитель
  (опционально), дата создания (системная); id — UUID;
- **история состояний** (`TaskState`): название состояния + дата начала; все id —
  UUID, порядок — служебное `seq` на задачу (`UNIQUE (task_id, seq)`);
  append-only, начальная запись «СОЗДАНА»;
- **текущее состояние** — отдельный запрос (запись с `max(seq)`);
- схема БД создаётся и обновляется **Hibernate** (`ddl-auto: update`), Flyway
  отсутствует; хранение — **файловый H2** `./data/h2/tasks` (DEC-002/DEC-007);
- REST API (5 эндпоинтов, тела — ровно 2 DTO `Task`/`TaskState`,
  `toDto()`/`fromDto()` в сущностях):

| Метод | Путь | Результат |
|---|---|---|
| POST | `/api/v1/tasks` | 201 + `Location` |
| GET | `/api/v1/tasks/{id}` | задача |
| GET | `/api/v1/tasks/{id}/history` | JSON-массив состояний (по `seq ASC`) |
| GET | `/api/v1/tasks/{id}/state` | текущее состояние |
| PUT | `/api/v1/tasks/{id}/state` | новая запись в историю |

- единый формат ошибок `ApiError` (400 с `fields`, 404, 500 без стектрейсов).

## Как запустить

```bash
# из каталога process-model/ (каталог определяет место ./data/h2)
./mvnw -B -pl process-model spring-boot:run
# или fat-jar
java -jar process-model/target/process-model-0.0.1-SNAPSHOT.jar
```

Пример:

```bash
curl -s -X POST localhost:8081/api/v1/tasks \
  -H 'Content-Type: application/json' \
  -d '{"name":"Пример","urgency":"HIGH","assignee":"ivan.petrov"}'
curl -s localhost:8081/api/v1/tasks/<id>/state
```

## Подтверждение критериев приёмки

- AC-01..AC-06 — **6/6 подтверждены** (22 IT-теста: `TaskApiIT` 21 +
  `PersistenceIT` 1; 27 unit-тестов; `./mvnw -B verify` — BUILD SUCCESS,
  5 модулей). Доказательства — `03-testing/round-02/test-report.md`.
- Review — **APPROVED** (`01-architecture/review.md`), дизайн согласован
  пользователем (DEC-016, `01-architecture/approval.md`).
- Дефектов: 0 (blocker/major/minor).

## Известные ограничения

1. Конфликт параллельных `changeState` одной задачи → 500 (после `UNIQUE`
   по `seq`; осознанное ограничение ADR-006/§17, retry вне scope).
2. `ddl-auto: update` не удаляет колонки/таблицы при удалении полей из
   сущностей, дреф схемы не детектится (ADR-007).
3. `./data/h2` создаётся относительно каталога запуска (рекомендован
   запуск из `process-model/`).
4. Non-blocking замечания ревью: NB-01 (лишний конструктор `Task`),
   NB-02 (избыточный атрибут `@JoinColumn`), NB-03 (PII-риск в WARN-логе
   нечитаемого тела — вынесено в отдельную задачу).
5. Вне scope (per requirements): список задач, редактирование/удаление
   задач, аутентификация, маршрутизация через gateway.

## Ответ пользователя

**Замечания** (2026-12-01, итерация сдачи 1/3), зафиксированы как **DEC-019**:

1. Пакет `config` — убрать.
2. Класс `ModuleInfo` — удалить.
3. Проанализировать исходный код на предмет ненужных классов и убрать лишнее.

## Вердикт

**DELIVERY_REWORK** — полный цикл доработок: DEVELOPMENT round-03 →
ARCHITECTURE_REVIEW → TESTING → DELIVERY (повтор, итерация 2/3).
