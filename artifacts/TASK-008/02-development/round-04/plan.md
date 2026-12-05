# Plan: TASK-008 — 02-development, round-04 (backend, ревизия 2 дизайна, DEC-010 + ADR-007/ADR-008)

## Контекст

Ревизия 2 дизайна (`01-architecture/design.md`, `tasks.md` T-13..T-20) **согласована
пользователем** (ARCHITECTURE_APPROVAL, итерация 2/3 → `APPROVED_BY_USER`). Основание —
**DEC-010** (замечание пользователя на сдаче round-03) + ADR-007 (хранение
`processInstanceId`/`processKey`, переходное «НЕ ОПРЕДЕЛЕНО», защита от повторного запуска,
эндпоинт обратной связи, резервная корреляция) + ADR-008 (debug-логирование приёма/обработки
событий).

Ревизия 1 (T-01..T-12) реализована и согласована; **не переписывается**. Ревизия 2
добавляет **только** `process-model` (backend). `process-engine`/`process-gateway` — **без
изменений** (дизайн §2; контракт запуска из ревизии 1 уже передаёт `businessKey`/переменную
`taskId`).

**Зона данного раунда (backend, developer):** `process-model/**` (main + unit-тесты) +
`artifacts/TASK-008/02-development/round-04/**`.

- Не затрагиваю: `process-ui/**` (это T-19 — зона frontend), `process-engine`/`process-gateway`,
  `01-architecture/**`, `03-testing/**`, `*IT.java`, `pom.xml`.

## Закрываемые задачи (ревизия 2 — backend)

| Задача | Работа |
|---|---|
| T-13 | `domain/Task`: поля `processInstanceId`/`processKey` (nullable) + геттеры/сеттеры; `toDto` несёт их; `fromDto` игнорирует |
| T-14 | `dto/Task`: поля `processInstanceId`/`processKey`; `dto/TaskProcessLink` (новый) |
| T-15 | `TaskService`: `isLaunchable(state, processInstanceId)` + `associateProcess(id, link)` (409-guard + append «НЕ ОПРЕДЕЛЕНО»); обновить `createTask`/`getTask`/`listTasks`; `TaskProperties.undefinedState` |
| T-16 | `TaskController`: `POST /api/v1/tasks/{id}/process`; `GlobalExceptionHandler`: `TaskAlreadyInProcessException` → 409 |
| T-17 | `TaskEventService`/`TaskEventConsumer`: переходное «НЕ ОПРЕДЕЛЕНО» (COMPLETED/TASK_COMPLETED); резервная корреляция по `processInstanceId`; резервная запись `processInstanceId`; `TaskRepository.findByProcessInstanceId` |
| T-18 | unit-тесты по T-13..T-17 |
| T-20 | debug-логирование приёма/обработки событий (ADR-008): `TaskEventConsumer` + `TaskEventService` + `application.yml logging.level.*` |
| (T-19) | **НЕ в этом раунде** — UI (колонка «процесс», вызов `associateTaskProcess`) — зона frontend. |

## Порядок реализации

1. Домен + DTO + DTO-вход (`Task`, `TaskProcessLink`), исключение `TaskAlreadyInProcessException`,
   обработчик 409.
2. `TaskProperties.undefinedState`; `TaskRepository.findByProcessInstanceId`.
3. `TaskService`: `isLaunchable(state, processInstanceId)` + `associateProcess`; обновить
   `createTask`/`getTask`/`listTasks`.
4. `TaskEventService`: `applyProcessEvent(+processInstanceId)`, маппинг «НЕ ОПРЕДЕЛЕНО»,
   резервная запись `processInstanceId`, DEBUG-логи.
5. `TaskEventConsumer`: сигнатура `ConsumerRecord` (topic/partition/offset), резервная
   корреляция, DEBUG-логи; `TaskController`: новый эндпоинт; `application.yml`
   (`undefined-state`, `logging.level.*`).
6. Обновить unit-тесты (конструкторы DTO, новые сценарии) + новые тесты.
7. Прогон `./mvnw -B -pl process-model -am test` → BUILD SUCCESS; затем `-am verify`
   (IT тестировщика не править; при ожидаемом падении — зафиксировать).

## Затрагиваемые файлы (зона разработчика)

См. `changes.md` (таблица файл → изменение → зачем → задача).

## Не затрагиваю (зоны вне разработчика)

- `*IT.java`, `src/test/resources/it/**` — зона тестировщика (см. само-проверку: падение
  `TaskEventConsumerIT` требует обновления контракта тестировщиком).
- `process-ui/**` (T-19 — frontend), `process-engine/**`, `process-gateway/**`.
- `01-architecture/**`, `03-testing/**`, `pom.xml`.
