# Plan: TASK-008 — 02-development, round-03 (backend, REWORK, DEF-001)

## Контекст

Round-02 (DELIVERY_REWORK, DEC-008) ввёл в record DTO
`process-model/.../dto/Task.java` **примитивный** `boolean launchable`.
Это привело к регрессу контракта (NFR-05, AC-05, AC-06): `POST /api/v1/tasks`
без поля `launchable` → 400 `Cannot map 'null' into type 'boolean'`
(Jackson 3, `FAIL_ON_NULL_FOR_PRIMITIVES`).

Решение менеджера — **DEC-009**: заменить примитивный `boolean launchable`
на boxed `Boolean launchable` в record DTO `Task`.

## Закрываемый дефект

- **DEF-001** (blocker): `POST /api/v1/tasks` без поля `launchable` → 400.

## Шаги

1. В `dto/Task.java` заменить `boolean launchable` → `Boolean launchable`;
   обновить javadoc (boxed, `null` на входе, `true/false` в ответе).
2. Проверить потребителей record DTO `Task` в process-model (domain/Task.toDto,
   service/TaskService, unit-тесты) — привести к `Boolean` при необходимости.
   `Boolean` на выходе (сериализация) остаётся `true/false`; на входе отсутствие
   поля → `null`.
3. Прогнать unit-тесты, затем `verify` (IT тестировщика не трогать).

## Затрагиваемые файлы

| Файл | Действие |
|---|---|
| `process-model/src/main/java/.../dto/Task.java` | `boolean` → `Boolean` |
| `process-model/src/test/java/.../domain/TaskDtoTest.java` | + регрессионный тест на `null`-launchable |

## Не затрагиваю (зоны вне разработчика)

- `*IT.java` и `src/test/resources/it/**` (зона тестировщика).
- `01-architecture/**`, `03-testing/**`.
- `process-ui/**` (фронтенд-часть).
- `pom.xml`.
