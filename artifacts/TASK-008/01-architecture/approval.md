# Approval: TASK-008 (ARCHITECTURE_APPROVAL, ревизия 3)

- Роль: manager
- Раунд: 06
- Итерация: 3/3 (ревизия 3)
- Вердикт: ожидает решения пользователя
- Дата: 2026-12-06

## Сводка решения

**DEC-012** — состояние задачи из `data.taskStatus` события (processVariable `taskStatus`); при отсутствии — `"! " + taskDefinitionKey`; постоянное «НЕ ОПРЕДЕЛЕНО» снимается.

**DEC-013** — задать processVariable `taskStatus` («На согласовании») на userTask в `sample-process.bpmn` для человекочитаемого live-статуса.

**DEC-014** — на `PROCESS_COMPLETED` при пустых `taskStatus` и `taskDefinitionKey` → состояние «ЗАВЕРШЕНО».

**DEC-015** — удалить устаревшие `undefined-state`/`event-state-mapping`; источник состояния — `taskStatus`.

**ADR-009** — источник состояния `taskStatus` + fallback `! <key>` + «ЗАВЕРШЕНО» на завершении; суперседирует ADR-005 и частично ADR-007. `launchable`, корреляция, дедупликация — сохраняются.

**Причина «состояние застряло на НЕ ОПРЕДЕЛЕНО»:** после DEC-011 Kafka-подключение восстановлено, но состояние производилось от `eventType`/`undefinedState`; теперь источник — `taskStatus` из процесса (читаемый статус), с fallback.

**Затрагиваемые файлы:** `process-engine/**` (TaskEventPayload + слушатели + bpmn/sample-process.bpmn + unit), `process-model/**` (TaskProperties/application.yml — удаление undefined-state/event-state-mapping; TaskEventService/TaskEventConsumer — источник taskStatus/fallback/«ЗАВЕРШЕНО»; unit), `process-ui` — без существенных изменений. `process-gateway` — без изменений.

**Проверка:** `./mvnw -B verify` (BUILD SUCCESS), IT движка/модели (taskStatus, fallback, «ЗАВЕРШЕНО», ДEC-013 BPMN).

## Ответ пользователя

Ожидается подтверждение пользователя.
