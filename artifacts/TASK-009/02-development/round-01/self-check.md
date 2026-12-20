# Self-check: TASK-009, 02-development, round-01 (backend process-engine, разработчик)

## Команды и результаты

Все команды — из корня проекта (`/home/region.cbr.ru/69tytaria/projects/github/sample-process`).

| Команда | Результат |
|---|---|
| `./mvnw -B -pl process-engine test` | **BUILD SUCCESS** — 66 unit-тестов, 0 failures/errors/skipped |
| `./mvnw -B -pl process-engine verify` | **BUILD SUCCESS** — unit (66) + failsafe `*IT` (15) без регресса, 0 failures |

### Детали unit-тестов (surefire)

| Тест | Кол-во | Статус |
|---|---|---|
| `ProcessServiceTest` | 23 (было 15 → +8) | PASS |
| `ProcessControllerTest` | 17 (было 11 → +6) | PASS |
| прочие `*Test` (listener/delegate/event/kafka/EngineApplication) | 26 | PASS |
| **Итого** | **66** | PASS |

### Интеграционные `*IT` (failsafe, зона тестировщика — не изменялись)

- `Tests run: 15, Failures: 0, Errors: 0, Skipped: 0` — существующие IT (`ProcessesApiIT`, `ProcessStartApiIT`, `ProcessStartWithTaskIdIT`, `ProcessLifecycleEventsIT`) не регрессируют (NFR-05).

## Покрытие новой логики

- `getProcessBpmn`:
  - пустой/blank ключ → `IllegalArgumentException`;
  - не найдено → `ProcessNotFoundException`;
  - найдено → `latestVersion()` вызван, `getProcessModel(processDefinitionId)` вызван, DTO содержит корректные `processKey/version/deploymentId/resourceName/bpmnXml` (AC-03).
- `deleteProcess`:
  - пустой/blank ключ → `IllegalArgumentException`;
  - нет деплоев → `ProcessNotFoundException`;
  - несколько `deploymentId` → каждый удалён `deleteDeployment(id, true)` (AC-04);
  - `ProcessEngineException` при каскадном удалении не перехватывается (→ 500).
- Контроллер: GET `.../bpmn` → 200 + DTO, 404, 400; DELETE `.../{key}` → 204, 404, 400. Пути существующих эндпоинтов не тронуты.
- Маппинг 400/404/500: `GlobalExceptionHandler` уже обрабатывает `ProcessNotFoundException`→404, `IllegalArgumentException`→400, generic→500 (T-04, правок не потребовалось).

## Известные ограничения

- Unit-тесты запускаются **без Spring-контекста** (Mockito/MockMvc standalone), без `./data/h2`, без сети/брокера — не зависят от окружения и порядка.
- Интеграционные `*IT` (каскадность удаления, версии, `POST /start`/`POST /processes`) — **зона тестировщика**; мной не создавались и не изменялись, контракт описан в `changes.md`.
- Мультиресурсный деплой (несколько определений в одном деплое) каскадно удаляет и их — ограничение зафиксировано в ADR-003/design.md §14 (в контуре один BPMN-ресурс на деплой). Вопрос менеджеру не требуется — решение Q-ARCH-01/DEC-005 принято (вариант A).
- `readProcessModel` при `IOException` бросает `IllegalStateException` → generic → 500 (не маскируется в 4xx); в устоявшемся контуре чтение из движка `IOException` не встречается.

## Проверка зон записи

- Изменения только в `process-engine/src/main/**`, `process-engine/src/test/**` (кроме `*IT.java`), `artifacts/TASK-009/02-development/**`.
- Не тронуты: `process-gateway`, `process-model`, корневой `pom.xml`, `process-engine/pom.xml`, существующие контракты `POST /processes` и `POST .../start`, любые `*IT.java`, `src/test/resources/it/**`.
- В git не попадают `data/**`, `target/**`, секреты.

## Вердикт

**READY_FOR_REVIEW** — сборка зелёная, unit-тесты есть, `changes.md` заполнен, маппинг 400/404/500 подтверждён.
