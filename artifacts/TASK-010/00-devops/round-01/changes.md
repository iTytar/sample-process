# changes.md — TASK-010, 00-devops, round-01 (диагностика рантайма)

Изменения конфигурации/инфраструктуры в ходе диагностики. Java-код, `pom.xml`, исходный BPMN
(`process-engine/src/main/resources/bpmn/sample-process.bpmn`) **не изменялись** (зоны разработчика/архитектора).

## Изменённые/добавленные файлы

### 1. `docker-compose.yml` (изменено) — сервис `process-engine`
Добавлены переменные окружения и том для **файлового лога движка** (запрошено пользователем в рамках диагностики):

```yaml
environment:
  # (было только KAFKA_BOOTSTRAP_SERVERS)
  LOGGING_LEVEL_NET_TYT_PROCESS_ENGINE: DEBUG
  LOGGING_FILE_NAME: /app/logs/process-engine.log
volumes:
  # (было только ./.data/h2:/app/data/h2)
  - ./.data/logs:/app/logs     # файловый лог движка
```

- Причина: обеспечить полный/файловый лог движка (INFO+DEBUG) и персистентный вывод в `.data/logs`.
- Обратная совместимость: добавление переменных/тома не ломает прочие сервисы; значение по умолчанию
  в конфиге не затронуто. **Проверено:** `docker compose config` и `docker compose up` проходят.
- **Обратимо:** при необходимости удалить эти строки (или вынести в `.env`) — лог вернётся в консоль (`docker compose logs`).
- Решение по умолчанию `DEBUG` шумное для постоянной эксплуатации — рекомендация review перевести в `INFO`
  (см. `infra-report.md` §Риски и `questions-to-manager.md`).

### 2. Artifacts (новые, `artifacts/TASK-010/00-devops/round-01/`)
- `infra-report.md` — состояние окружения, версии, задеплоенная v5, диагноз.
- `env-config.md` — таблица переменных и диагностические переменные.
- `runbook.md` — команды подъёма/запуска/проверки/очистки.
- `changes.md` (этот файл).
- `questions-to-manager.md` — открытый вопрос.
- `step.json` — вердикт шага.
- `_log-chain-excerpt.txt` — фактическая цепочка «Шаг процесса [...]» из лога движка.

## Что НЕ изменено

- `process-engine/src/main/**` — нет.
- `pom.xml`, `mvnw`, модули — нет.
- Исходный `bpmn/sample-process.bpmn` — нет (в нём по-прежнему нет userTask «шаг 3»).
- `.env.example` — нет (секреты/новые свойства не добавлялись).
- Каталог `.data/**` — не удалялся (персистентный том с пользовательским определением v5).

## Примечания по конфигурации

- Файловый лог: `LOGGING_FILE_NAME` → `logging.file.name` (Spring Boot). Проверено, что файл
  `/app/logs/process-engine.log` реально пишется (11 864 байт, содержимое совпадает с консолью).
- Уровень логов: `LOGGING_LEVEL_NET_TYT_PROCESS_ENGINE=DEBUG` (в `application.yml` дефолт тоже DEBUG). Фактически
  подтверждено наличие INFO-строк `Шаг процесса [...]` и DEBUG-строк делегатов/CloudEvent.
