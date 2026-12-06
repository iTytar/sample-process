# План: TASK-008, 02-development, round 08

- Роль: developer (backend, process-model)
- Раунд: 08
- Основание: дизайн ревизии 5 (DEC-020/DEC-020-a), `01-architecture/approval.md` — APPROVED_BY_USER
- Статус дизайна: ревизия 5 (явный маппинг по типу события)

## Закрываемые задачи

- **T-23** (process-model, уточнение rev5): явный и простой маппинг состояния по типу
  события `stateTextFor(eventType, taskStatus, taskDefinitionKey)`.
- **T-25** (process-model, rev5): тот же маппинг — `PROCESS_COMPLETED` → «ЗАВЕРШЕНО»,
  `COMPLETED` → «НЕ ОПРЕДЕЛЕНО», `STARTED`/`TASK_*` → `taskStatus` | `"! <key>"`.

## Порядок

1. `TaskEventService` — `stateTextFor` принимает `eventType` первым аргументом; явный
   маппинг по типу события (rev5). Удалить неиспользуемое поле `taskProperties`.
2. `TaskEventConsumer` — проверка корректности передачи `eventType`/`taskStatus`/
   `taskDefinitionKey` в `applyProcessEvent` (уже передаёт — правок не требуется).
3. Unit-тесты: `TaskEventServiceTest` + `TaskEventConsumerTest` — обновить/дополнить под rev5.
4. Сборка unit (`./mvnw -B -pl process-model -am test`), затем verify (`-am verify`).

## Затрагиваемые файлы (зона разработчика)

- `process-model/src/main/java/net/tyt/process/model/service/TaskEventService.java`
- `process-model/src/test/java/net/tyt/process/model/service/TaskEventServiceTest.java`
- `process-model/src/test/java/net/tyt/process/model/kafka/TaskEventConsumerTest.java` (проверка,
  правок по существу не требует)

Вне зоны (не трогать): `process-engine`, `process-ui`, `01-architecture/**`, `03-testing/**`,
`*IT.java`, `pom.xml`.
