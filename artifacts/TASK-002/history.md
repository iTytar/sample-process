# История — TASK-002

## 2026-12-01T00:00:00Z — 00-intake
- Роль: manager
- Статус: IN_PROGRESS, вердикт: BLOCKED (ожидание ответов пользователя)
- Файлы: manifest.json, 00-intake/requirements.md, 00-intake/questions.md, 00-intake/decisions.md, 00-intake/step.json
- Вопросы: Q-MGR-01..05 отправлены пользователю
- Комментарий: базовые решения DEC-001..002 зафиксированы; детали
  интерфейса и доменных правил ждут ответов.

## 2026-12-01T00:30:00Z — 00-intake (завершение)
- Роль: manager
- Статус: DONE, вердикт: READY_FOR_ARCHITECTURE
- Файлы: 00-intake/{requirements,questions,decisions,step}; manifest.json
- Вопросы: Q-MGR-01..05 → DEC-003..007 (все закрыты ответами пользователя)
- Комментарий: urgency — enum LOW/MEDIUM/HIGH/CRITICAL; assignee — строка
  (255); состояния — открытые (100), смена через сервис, начальное
  «СОЗДАНА»; process-model — Spring Boot-приложение REST, порт 8081;
  файловый H2 везде (тесты — отдельный файл). Дальше — 01-architecture.
  Коммит: TASK-002: 00-intake.

## 2026-12-01T00:40:00Z — 00-intake (коммит)
- Роль: manager
- Статус: DONE
- Комментарий: права на коммиты у менеджера уже были (git add/commit/log
  в manager.md); предыдущий отказ был из-за формата команды (`git -C ...`).
  Коммит выполнен в стандартном формате: TASK-002: 00-intake.

## 2026-12-01T02:40:00Z — 01-architecture
- Роль: architect
- Статус: DONE, вердикт: READY_FOR_DEVELOPMENT
- Файлы: 01-architecture/design.md, adr/ADR-001..ADR-005, tasks.md (T-01..T-06),
  questions-to-manager.md, step.json
- Вопросы: Q-ARCH-01..03 (не блокирующие) → DEC-008..010:
  `data/` в корневой .gitignore (менеджер применил); assignee — опциональна;
  actuator health/info на 8081.
- Комментарий: менеджер проверил артефакты (design.md, tasks.md, step.json).
  Дальше — 02-development round-01 (T-01..T-06).
