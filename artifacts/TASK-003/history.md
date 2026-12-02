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
