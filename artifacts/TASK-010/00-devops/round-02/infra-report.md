# infra-report.md — TASK-010, 00-devops, round-02 (логи process-model: INFO+DEBUG+файл)

- Задача: **TASK-010** — настройка логов `process-model` (INFO+DEBUG+файл) с выводом имени шага (`taskName`)
- Шаг: 00-devops, round-02
- Роль: devops
- Дата: 2026-12-06
- **Вердикт: READY** (см. `step.json`)

## Контекст изменения

Пользователь запросил, чтобы логи были **не только из `process-engine`, но и из `process-model`**, и чтобы в них
выводилось **имя шага (`taskName`)**. В round-01 настроен файловый/DEBUG-лог только для движка
(`LOGGING_LEVEL_NET_TYT_PROCESS_ENGINE=DEBUG`, `LOGGING_FILE_NAME=/app/logs/process-engine.log`, том
`./.data/logs:/app/logs`). В round-04 developer добавляет `taskName` в INFO-строку «Применено событие движка»
(`TaskEventConsumer.java`) — задача devops: зеркально настроить логирование `process-model`.

## Версии окружения (из round-01, проверялись ранее)

| Компонент | Версия |
|---|---|
| Java | 25.0.3 (LTS) |
| Maven (wrapper) | 3.9.16 |
| Docker | 25.0.5~astra1 |
| Docker Compose | 2.20.2~astra1 |
| Брокер Kafka | apache/kafka:3.9.1 (KRaft single-node) |

## Состояние окружения на момент round-02

- Стенд `docker compose` **снят** (по завершении round-01 выполнена очистка); изменения конфигурации не требуют
  пересборки образов (только переменные окружения + том), но пересборка `process-model` нужна, чтобы в лог попал
  `taskName` из developer round-04.
- `docker compose config` после правок — **OK** (конфиг валиден, образы не собираются на этом раунде).

## Проверка конфигурации после правки

- `docker compose config` → **COMPOSE_CONFIG_OK** (структура корректна).
- Блок `process-model` в результирующем конфиге содержит:
  - `LOGGING_FILE_NAME: /app/logs/process-model.log`,
  - `LOGGING_LEVEL_NET_TYT_PROCESS_MODEL_KAFKA: DEBUG`,
  - `LOGGING_LEVEL_NET_TYT_PROCESS_MODEL_SERVICE: DEBUG`,
  - bind-mount `.data/logs:/app/logs`.
- Общий том с движком подтверждён: и `process-engine` (строки 77-78), и `process-model` (строки 149-150)
  монтируют один и тот же путь хоста `.../.data/logs` → `/app/logs`. Оба сервиса пишут файловые логи в один
  хост-каталог `.data/logs/` (process-engine.log и process-model.log) и переживают down/up.

## Наблюдаемость (лог process-model)

- `logging.level.net.tyt.process.model.kafka` = `${LOGGING_LEVEL_NET_TYT_PROCESS_MODEL_KAFKA:DEBUG}` (дефолт DEBUG).
- `logging.level.net.tyt.process.model.service` = `${LOGGING_LEVEL_NET_TYT_PROCESS_MODEL_SERVICE:DEBUG}` (дефолт DEBUG).
- INFO-строка «Применено событие движка» (с `taskName`, `taskStatus`, `taskDefinitionKey` — developer round-04)
  печатается **при INFO**; DEBUG добавляет детали приёма/корреляции события и перехода состояния (service).
- Секретов/PII в логе нет (NFR-04): выводятся `taskId`, `eventType`, `eventId`, `taskName`, `taskStatus`,
  `taskDefinitionKey`, `seq`, источник/тип события.

## Риски

- Уровень `DEBUG` по умолчанию для `process-model` — шумный для постоянной эксплуатации (как и у движка в round-01).
  Рекомендация review — точечный `INFO` в постоянной эксплуатации, `DEBUG` для диагностики. Решение по умолчанию
  оставлено `DEBUG` по требованию пользователя (см. `questions-to-manager.md`).
- Доступность `taskName` в INFO-логе зависит от готовности developer round-04 (`TaskEventConsumer`). Если
  `taskName` ещё не в мастере, строка лога печатается без него, пока не будет пересобран образ — это не дефект
  окружения, а зависимость от стадии разработки.
