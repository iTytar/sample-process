# changes.md — TASK-010, 00-devops, round-03 (диагностика)

В round-03 **изменений конфигурации/инфраструктуры не вносилось** — окружение уже настроено
(round-01: лог движка, round-02: лог модели + тома). Раунд — диагностическая проверка по дефекту
DEC-009/DEC-014 («нет событий шагов 2/3»).

## Просмотрено/подтверждено

- `docker-compose.yml` — 4 сервиса healthy; общие тома `./.data/h2:/app/data/h2`,
  `./.data/logs:/app/logs` (движок + модель) — без изменений.
- `process-engine/src/main/resources/bpmn/sample-process.bpmn` — актуальная репо-модель:
  2-шаговая (setTaskStatus/sampleTask), ручные node-listener'ы вычищены (DEC-013, ADR-013).
- `.data/logs/process-engine.log`, `.data/logs/process-model.log` — анализ фактической цепочки.
- H2-БД `./.data/h2/engine.mv.db` — `ACT_RU_TASK`/`ACT_HI_PROCINST`/`ACT_RU_EXECUTION`/
  `ACT_HI_INCIDENT`/`ACT_RE_PROCDEF`/`ACT_RE_DEPLOYMENT` — read-only.

## Что НЕ изменялось (явно)

- `src/main/**`, `src/test/**` (зоны developer) — нет.
- `pom.xml`, BPMN в репо — нет.
- `.env` / `.env.example` — нет (секретов/переменных не добавлялось).
- `Artifacts` других ролей — нет.

## Установленные факты (итог, без правок)

1. Node-события с именем шага публикуются для всех узлов (шаг 1/2/3), модель их применяет —
   **глобальная публикация работает** (цель TASK-010 на node-level STARTED достигнута).
2. Процесс останавливается на **wait-state userTask «Шаг 3»** — ожидается завершение задачи.
3. Инцидентов нет (0). Инфраструктура исправна.
4. Побочно — **двойная публикация** на `sampleTask` (шаг 2): в задеплоенной внешней модели
   `user-v5-process.bpmn` остался ручной `camunda:executionListener`, глобальный parse-listener
   добавляет свой (риск №6 ADR-013). Зона developer/architect — вычистка ручного слушателя.

Обратимость: правок окружения не было, поэтому и откат не требуется.
