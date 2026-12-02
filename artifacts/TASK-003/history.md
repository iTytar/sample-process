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
- Решения: DEC-001..009.
- Комментарий: intake закрыт; из REQUIREMENTS заданы FR-01..06 и AC-01..06.
  Дальше — ARCHITECTURE.

## 2026-12-02T09:00:00Z — 01-architecture (round-01, ревизия 1)
- Роль: architect (3 запуска: первый оборван HTTP 400, но design.md создан;
  второй — ADR-001..003/tasks/step/questions; третий — ADR-004/005)
- Статус: DONE, вердикт: READY_FOR_DEVELOPMENT
- Файлы: design.md, adr/ADR-001..005, tasks.md (T-01..T-08), step.json,
  questions-to-manager.md (Q-ARCH-01..03)
- Ключевые решения (ревизия 1): ADR-001 (standalone-ядро Camunda 7.24 вместо
  Boot-стартера — несовместимость с Boot 4.2.0; Proposed), ADR-002
  (ExecutionListener start/end), ADR-003 (KafkaTemplate + @EmbeddedKafka),
  ADR-004 (независимость от process-model), ADR-005 (REST 202/400/404).
- Вопросы менеджеру: Q-ARCH-01 (отклонение от DEC-003 — standalone vs starter),
  Q-ARCH-02 (202 vs 200), Q-ARCH-03 (data.taskId null в EXITED).
- Комментарий: дизайн готов. Дальше — ARCHITECTURE_APPROVAL.

## 2026-12-02T10:00:00Z — 01-architecture (ревизия 2, вариант B)
- Роль: architect (ревизию 2 выполнил; step.json/questions дозаполнил менеджер
  после исчерпания лимита шагов архитектором)
- Статус: DONE, вердикт: READY_FOR_DEVELOPMENT (ревизия 2)
- Решения ARCHITECTURE_APPROVAL (DEC-010/011/012): Camunda через
  camunda-bpm-spring-boot-starter + понижение process-engine до Boot 4.0.x
  (вариант B, отклонение от NFR-02 для модуля); start → 202; data.taskId
  допускает null в EXITED.
- Изменено: design.md ревизия 2 (§0/§3.3/§4/§11/§13..§17), ADR-001 → Accepted
  (вариант B), tasks.md (T-01..T-08), step.json, questions-to-manager.md
  (Q-ARCH-01/02/03 закрыты).
- Комментарий: готова ревизия 2. Дальше — повторное согласование с
  пользователем (итерация 1/3) по изменённому дизайну.

## 2026-12-02T11:00:00Z — 01-architecture (ревизия 3, DEC-013)
- Роль: architect
- Статус: DONE, вердикт: READY_FOR_DEVELOPMENT (ревизия 3)
- Правка пользователя (DEC-013): события переименованы ENTERED→STARTED,
  EXITED→COMPLETED (type=com.tyt.process.task.started/.completed;
  data.eventType STARTED|COMPLETED; enum TaskEvent).
- Изменено: design.md ревизия 3 (§2/§3.2/§9..§10/§12..§17), ADR-002/003,
  tasks.md, step.json (revision 3), questions-to-manager (Q-ARCH-04 закрыт).
- Оставшиеся ENTERED/EXITED — только исторические ссылки в журнале ревизий.
- Комментарий: ревизия 3 готова. Дальше — ARCHITECTURE_APPROVAL (повторное
  согласование ревизии 3 с пользователем, итерация 1/3).
