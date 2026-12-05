# Self-check: TASK-008 — 02-development, round-03 (REWORK, DEF-001)

## Изменение

`process-model/.../dto/Task.java`: `boolean launchable` → `Boolean launchable`
(decisions.md, DEC-009). Больше правок в main-коде не потребовалось.

## Команды и результат

| Команда | Результат |
|---|---|
| `./mvnw -B -pl process-model -am test` | **BUILD SUCCESS** — unit: Tests run: 47, Failures: 0, Errors: 0, Skipped: 0 |
| `./mvnw -B -pl process-model -am verify` | **BUILD SUCCESS** — unit 47/47 + failsafe IT 41/41 (TaskApiIT 24, TaskListIT 13, PersistenceIT 1, TaskEventConsumerIT 3) |

## Сериализация/десериализация (проверено)

- **Ответ (выход)**: `launchable` сериализуется как `true`/`false` — подтверждено
  IT тестировщика `TaskApiIT` (`response.body().get("launchable").asBoolean()`)
  и `TaskListIT` (`hasNonNull("launchable")` → `asBoolean()`), все зелёные.
- **Вход (POST без поля)**: boxed `Boolean` → Jackson кладёт `null`, `400`
  отсутствует; `null` далее не переносится в сущность (fromDto его игнорирует,
  §7.2). Подтверждено: IT `TaskApiIT` (POST без/с `launchable` → 201) зелёные.
- Глобальные настройки Jackson **не менялись** — boxed `Boolean` решает без
  изменения конфигурации.

## Потребители record DTO `Task` (проверены)

| Место | Вердикт |
|---|---|
| `domain/Task.toDto(boolean launchable)` | ок — продюсер, примитив автобоксится на конструкторе; `null` не передаётся |
| `service/TaskService` (`createTask`/`getTask`/`listTasks`) | ок — читает `toDto(...)`, не читает поле напрямую; `fromDto` поле не переносит |
| `domain/Task.fromDto` | ок — поле не переносит (системное, §7.2); правка тип не ломает |
| unit-тесты `TaskDtoTest`/`TaskServiceTest`/`TaskStateDtoTest`/`TaskEventServiceTest` | ок — `isTrue()/isFalse()` на `Boolean` работают; конструкторы с `false`/`true` автобоксируются |
| `*IT.java` (TaskApiIT/TaskListIT) | ок — не правил (зона тестировщика), зелёные |

## Известные ограничения

- Нет `nullable`-аннотации `@NotNull`/`@Null` на `launchable`: оно системное
  (вычисляется) и на входе не участвует — отсутствие `null`-валидации намеренное
  (§7.2, DEC-009).
- Тесты не содержат реальных данных и секретов; конфигурация не трогалась.

## Очистка окружения

- Внешние процессы/контейнеры не поднимались. `@EmbeddedKafka` (в IT)
  тестировщика поднимается и гасится самим Maven-failsafe; остаточный шум в логах
  Kafka (`LogDirFailureChannel`/checkpoint) — известное поведение teardown,
  не влияет на результат (BUILD SUCCESS). Временные каталоги `/tmp/kafka-...`
  создаются и удаляются Testcontainers/embedded-Kafka в рамках IT.
