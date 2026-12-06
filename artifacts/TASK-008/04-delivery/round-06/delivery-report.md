# Delivery Report: TASK-008 (round-06)

- Роль: manager
- Раунд: 06
- Вердикт: ожидает решения пользователя (принять / замечания)
- Дата: 2026-12-06

## Что реализовано (ревизия 3, итог)

**UI (`process-ui/frontend`):** иконка «Запуск» (▶) только для `launchable=true`; модал выбора процесса + запуск с передачей id задачи; колонка «Процесс» (`processKey`+`processInstanceId`, `-` при null); ручная смена статуса удалена (статус ведёт процесс). Хардкод `'СОЗДАНА'` отсутствует.

**Backend (process-engine + process-model):**
- **process-engine:** `POST /processes/{key}/start` с опц. телом `{taskId}` → businessKey=id задачи + variable `taskId`; в событиях `data.taskStatus` (processVariable `taskStatus`); событие `PROCESS_COMPLETED`; **демо-процесс переведён на авто-прогресс** (`setTaskStatus` (delegate) → `sampleTask` (autocomplete delegate) → endEvent) — демо само доходит до конца (цепочка `STARTED→COMPLETED→PROCESS_COMPLETED`).
- **process-model:** Kafka-потребитель `task-events`: корреляция по `businessKey` (+ резервная по `processInstanceId`), дедупликация по `sourceEventId`, **состояние из `data.taskStatus`**, при пустом — `"! " + taskDefinitionKey`, при пустых обоих на завершении — **«ЗАВЕРШЕНО»** (DEC-014). Хранение `processInstanceId`/`processKey`; `launchable = state==СОЗДАНА && processInstanceId==null` (**повторный запуск недоступен**, `POST /tasks/{id}/process` → 409). Переходное «НЕ ОПРЕДЕЛЕНО» и устаревшие `undefined-state`/`event-state-mapping` удалены (DEC-015). DEBUG-логирование событий (ADR-008).
- **process-gateway:** без изменений (маршрут `/api/v1/processes/**` активен).

## Как запустить / использовать

```bash
./mvnw -B verify
./mvnw -pl process-model,process-engine,process-gateway jib:dockerBuild
docker compose up -d    # kafka → model/engine → gateway
```
`http://localhost:8080/` → «Задачи». У «СОЗДАНА» без процесса — иконка ▶ → выбрать процесс → запустить. Демо-процесс исполняется автоматически: статус задачи → «На согласовании» (по `taskStatus`), в колонке «Процесс» — ключ + инстанс, повторный запуск недоступен.

## Подтверждение критериев приёмки

| AC | Результат | Способ подтверждения |
|---|---|---|
| AC-01 | ✅ | иконка только для `launchable=true`; прочие скрыта |
| AC-02 | ✅ | клик → модал выбора процесса (listProcesses) |
| AC-03 | ✅ | запуск передаёт задачу: businessKey=id задачи+variable taskId (ProcessStartWithTaskIdIT) |
| AC-04 | ✅ | статус из события движка: источник `taskStatus`/fallback/«ЗАВЕРШЕНО» (TaskEventConsumerIT) |
| AC-05 | ✅ | ручная смена удалена; создание/список без регресса |
| AC-06 | ✅ | `./mvnw -B verify` BUILD SUCCESS (71 IT) |
| AC-07 | ✅ | ошибки запуска — в модале |
| AC-08 | ✅ | повторный запуск недоступен: processInstanceId, POST→409 (TaskProcessLinkIT) |
| AC-09 | ✅ | состояние из `taskStatus`/`! <key>`/«ЗАВЕРШЕНО» (AC-09 тесты в TaskEventConsumerIT) |
| AC-10 | ✅ | колонка «процесс» (processKey+processInstanceId, `-` при null) |

Сборка зелёная: `./mvnw -B verify` — BUILD SUCCESS (gateway 2, model 54 IT, engine 15 IT). Ревью архитектора: APPROVED (rev1/2/3). Тест-отчёт: PASS (10/10 AC).

## Известные ограничения

- Цепочка демо — **3 события** (`STARTED→COMPLETED→PROCESS_COMPLETED`); `TASK_*`-уровневые события не публикуются (демо полностью автоматическое, serviceTask) — соответствует DEC-016; статус отражается по `taskStatus`.
- Финальный демо-статус = «На согласовании» (`taskStatus` сохраняется до конца); «ЗАВЕРШЕНО» — терминальный предохранитель (DEC-013/014).
- `processKey` при резервном (потребительском) сценарии может быть `null` (UI покажет `-`); обычно фиксируется синхронным `associateProcess`.
- Дедупликация на уровне приложения (нет DB-уникального индекса `(task_id, sourceEventId)`; ADR-004 §6.1).
- UI-сценарии подтверждены кодом/контрактом + сборкой; ручной прогон в браузере — на стороне пользователя.

## Очистка окружения

Сборка Maven — без внешних процессов/контейнеров; embedded-брокеры Kafka завершаются со сборкой. Предсуществующая MCP-инфраструктура (jira-mcp, ews-mcp, mcp-atlassian, qdrant) — вне scope задачи, не тронута. Окружение задачи **чистое**.
