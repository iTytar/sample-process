# Approval: TASK-008 (ARCHITECTURE_APPROVAL)

- Роль: manager
- Раунд: 01
- Итерация: 1/3
- Вердикт: **APPROVED_BY_USER**
- Дата: 2026-12-05

## Сводка решения

**Цель** — заменить ручную смену статуса на иконку «Запуск» (только для «СОЗДАНА»); запуск процесса с передачей задачи (businessKey + переменная); статус задачи проставляется из события движка (Kafka-consumer).

**Ключевые ADR:**
- **ADR-001** — расширение `POST .../{processKey}/start` опц. телом `{taskId}` → businessKey = id задачи + processVariable `taskId` (обратная совместимость).
- **ADR-002** — корреляция события↔задача через `businessKey` в `data` CloudEvent.
- **ADR-003** — событие `PROCESS_COMPLETED` (process-level listener) для фиксации завершения процесса.
- **ADR-004** — Kafka-потребитель в process-model (topic `task-events`, ручной ack, дедупликация по `sourceEventId`).
- **ADR-005** — маппинг «событие→состояние»: default = имя `eventType`, конфигурируемо.
- **ADR-006** — иконка «Запуск» для «СОЗДАНА» + модал выбора процесса вместо инлайн-редактора.

**Затрагиваемые файлы:** `process-engine/**` (+BPMN), `process-model/**` (+`spring-boot-starter-kafka`, конфиг), `process-ui/frontend/**`. `process-gateway` — без изменений. Контракт задач и обратная совместимость `start` сохранены.

**Проверка:** `./mvnw -B verify` (BUILD SUCCESS) + `npm run build`; end-to-end AC-04 через embedded Kafka; AC-01..07.

**Риски** (управляемые): доступность `taskId` как processVariable в Camunda 7.24 (проверится при реализации); маппинг меток; дедупликация на уровне приложения.

## Ответ пользователя

Пользователь **согласовал** дизайн (итерация 1/3) без замечаний → `APPROVED_BY_USER`. Переход к DEVELOPMENT.
