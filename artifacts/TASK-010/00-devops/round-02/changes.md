# changes.md — TASK-010, 00-devops, round-02 (логи process-model: INFO+DEBUG+файл)

Изменения конфигурации/инфраструктуры в рамках round-02 — зеркально движку (round-01), но для `process-model`.
Java-код, `pom.xml`, BPMN **не изменялись** (зоны разработчика/архитектора).

## Изменённые файлы

### 1. `process-model/src/main/resources/application.yml` (изменено) — блок `logging.level`

Было (INFO по каждому пакету, без env-переключаемости):
```yaml
logging:
  level:
    net.tyt.process.model.kafka: INFO
    net.tyt.process.model.service: INFO
```

Стало (каждый пакет env-переключаем, дефолт DEBUG):
```yaml
logging:
  level:
    net.tyt.process.model.kafka: ${LOGGING_LEVEL_NET_TYT_PROCESS_MODEL_KAFKA:DEBUG}
    net.tyt.process.model.service: ${LOGGING_LEVEL_NET_TYT_PROCESS_MODEL_SERVICE:DEBUG}
```

- Причина: пользователь хочет DEBUG-лог и из `process-model`. Сохранена гранулярность по пакетам `kafka`/`service`
  (ADR-008), но уровень поднят до DEBUG и сделан управляемым через env (зеркально движку).
- Обратная совместимость: при отсутствии env-переменных берется дефолт `DEBUG`; для постоянной эксплуатации
  можно вернуть `INFO` через те же переменные (или `LOGGING_LEVEL_NET_TYT_PROCESS_MODEL=INFO` для всего пакета).
- Java-код/`pom.xml`/BPMN не затронуты.

### 2. `docker-compose.yml` (изменено) — сервис `process-model`

Добавлены переменные окружения и том для **файлового лога модели** (зеркально движку):
```yaml
environment:
  # (было только KAFKA_BOOTSTRAP_SERVERS)
  LOGGING_LEVEL_NET_TYT_PROCESS_MODEL_KAFKA: DEBUG
  LOGGING_LEVEL_NET_TYT_PROCESS_MODEL_SERVICE: DEBUG
  LOGGING_FILE_NAME: /app/logs/process-model.log
volumes:
  # (было только ./.data/h2:/app/data/h2)
  - ./.data/logs:/app/logs     # файловый лог модели (общий том с движком)
```

- `LOGGING_FILE_NAME` → `logging.file.name` (Spring Boot) → файл `/app/logs/process-model.log`.
- `LOGGING_LEVEL_..._KAFKA`/`..._SERVICE` → `DEBUG` (плюс дефолт `DEBUG` в application.yml).
- Том `./.data/logs:/app/logs` — **общий с движком** (движок монтирует тот же путь), поэтому файлы
  `process-engine.log` и `process-model.log` лежат в одном хост-каталоге `.data/logs/` и переживают down/up.

## Что НЕ изменено

- `process-engine` / `process-gateway` блоки `docker-compose.yml` — нет (конфиг движка и gateway не тронут,
  обратная совместимость сохранена).
- `process-engine/**`, `process-gateway/**`, Java-код, `pom.xml`, BPMN — нет.
- `.env.example` — нет (новых секретов нет; переменные логов заданы по умолчанию в application.yml / compose).
- `.data/**` — не удалялся (персистентный том).

## Проверка

- `docker compose config` → **OK**; в результирующем конфиге `process-model` содержит env-переменные логов и
  bind-mount `.data/logs:/app/logs`.
- Общий том подтверждён (движок и модель → один путь хоста `.data/logs`).
- Обратимость: удаление добавленных строк возвращает консольный лог модели (`docker compose logs process-model`).
