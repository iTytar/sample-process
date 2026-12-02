# История — TASK-003

## 2026-12-01T11:30:00Z — 00-intake
- Роль: manager
- Статус: IN_PROGRESS, вердикт: BLOCKED (ожидание ответов пользователя)
- Файлы: manifest.json, 00-intake/requirements.md, 00-intake/questions.md, 00-intake/decisions.md, 00-intake/step.json
- Вопросы: Q-MGR-01..05 отправлены пользователю
- Комментарий: базовые решения DEC-001..002; детали (Camunda-версия,
  что считать «задачей», Kafka-топик/формат, зависимость от process-model,
  объём BPMN) ждут ответов.

## 2026-12-01T12:00:00Z — 00-intake (ответы пользователя)
- Роль: manager
- Статус: DONE, вердикт: COMPLETED
- Ответы: Q-MGR-01 Camunda 7 (встроенный); Q-MGR-02 task-узлы процесса
  Camunda; Q-MGR-03 один топик task-events + CloudEvents v1.0.1; Q-MGR-04
  независимый process-engine; Q-MGR-05 минимальный BPMN + REST.
- Спецификация CloudEvents v1.0.1 изучена (json-format.md): обязательные
  атрибуты specversion/id/source/type, необязательные subject/time/
  datacontenttype, медиа-тип application/cloudevents+json, данные — член data.
- Решения: DEC-003..009 (Camunda 7, узлы, CloudEvents-контракт, независимость,
  минимальный BPMN+REST, контракт CloudEvents, источник/данные события).
- Комментарий: intake закрыт; из REQUIREMENTS заданы FR-01..06 и AC-01..06.
  Дальше — ARCHITECTURE.

## 2026-12-02T09:00:00Z — 01-architecture (round-01)
- Роль: architect (3 запуска: первый оборван HTTP 400, но design.md создан;
  второй — ADR-001..003/tasks/step/questions; третий — ADR-004/005)
- Статус: DONE, вердикт: READY_FOR_DEVELOPMENT
- Файлы: design.md, adr/ADR-001..005, tasks.md (T-01..T-08), step.json,
  questions-to-manager.md (Q-ARCH-01..03)
- Ключевые решения: ADR-001 (standalone-ядро Camunda 7.24 вместо Boot-стартера —
  несовместимость с Boot 4.2.0; Proposed), ADR-002 (ExecutionListener start/end),
  ADR-003 (KafkaTemplate + @EmbeddedKafka), ADR-004 (независимость от
  process-model), ADR-005 (REST 202/400/404).
- Вопросы менеджеру: Q-ARCH-01 (отклонение от DEC-003 — standalone vs starter),
  Q-ARCH-02 (202 vs 200), Q-ARCH-03 (data.taskId может быть null в EXITED).
- Комментарий: дизайн готов. Дальше — ARCHITECTURE_APPROVAL (согласование с
  пользователем; Q-ARCH-01/02/03 решаются пользователем).
- Роль: manager
- Статус: DONE, вердикт: COMPLETED
- Ответы: Q-MGR-01 Camunda 7 (встроенный); Q-MGR-02 task-узлы процесса
  Camunda; Q-MGR-03 один топик task-events + CloudEvents v1.0.1; Q-MGR-04
  независимый process-engine; Q-MGR-05 минимальный BPMN + REST.
- Спецификация CloudEvents v1.0.1 изучена (json-format.md): обязательные
  атрибуты specversion/id/source/type, необязательные subject/time/
  datacontenttype, медиа-тип application/cloudevents+json, данные — член data.
- Решения: DEC-003..009 (Camunda 7, узлы, CloudEvents-контракт, независимость,
  минимальный BPMN+REST, контракт CloudEvents, источник/данные события).
- Комментарий: intake закрыт; из REQUIREMENTS заданы FR-01..06 и AC-01..06.
  Дальше — ARCHITECTURE.