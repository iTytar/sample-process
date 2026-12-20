# env-config.md — TASK-010, 00-devops, round-01

Раздел про переменные окружения. Источник шаблона — `.env.example` (корень проекта).
Секреты (`USER`/`PASSWORD` в `.env`) **не перечисляются и не выводятся** (NFR-04, правило безопасности).

## Переменные из `.env.example`

| Переменная | По умолчанию | Заполнено в `.env`? | Комментарий / правило валидации |
|---|---|---|---|
| `PROJECT_GROUP` | `net.tyt.process` | не задаётся | Имя (группа) образов Jib; совпадает с `image:` в compose |
| `PROJECT_VERSION` | `0.0.1-SNAPSHOT` | не задаётся | Версия образа |
| `KAFKA_IMAGE` | `apache/kafka:3.9.1` | не задаётся | Образ брокера |
| `KAFKA_BOOTSTRAP_SERVERS` | `kafka:29092` | не задаётся | Внутренний bootstrap для сервисов (внутри сети compose) |
| `GATEWAY_PORT` | `8080` | не задаётся | Публикуемый порт gateway |
| `MODEL_PORT` | `8081` | не задаётся | Публикуемый порт model |
| `ENGINE_PORT` | `8082` | не задаётся | Публикуемый порт engine |
| `KAFKA_EXT_PORT` | `9092` | не задаётся | Публикуемый порт брокера наружу |

- В `.env.example` секретов нет (NFR-03). Правила валидации (дизайн `§7`) не менялись — новых секретов и
  свойств не добавлялось. Изменения в этом раунде — только диагностические переменные **движка** (см. ниже).

## Переменные движка (использованы для диагностики)

Заданы в `docker-compose.yml` (service `process-engine.environment`) и читаются Spring Boot автоматически:

| Переменная (env) | Spring-свойство | Значение в раунде | Назначение |
|---|---|---|---|
| `KAFKA_BOOTSTRAP_SERVERS` | `spring.kafka.bootstrap-servers` | `kafka:29092` | Внутренний адрес брокера (как и раньше) |
| `LOGGING_LEVEL_NET_TYT_PROCESS_ENGINE` | `logging.level.net.tyt.process.engine` | `DEBUG` | Полный лог пакета движка (шаги/делегаты/CloudEvent) |
| `LOGGING_FILE_NAME` | `logging.file.name` | `/app/logs/process-engine.log` | **Файловый вывод лога движка** (+ том `./.data/logs:/app/logs`) |

> Уровень по умолчанию в `application.yml` — `${LOGGING_LEVEL_NET_TYT_PROCESS_ENGINE:DEBUG}` (дефолт DEBUG).
> В этом раунде env-переменная задана явно и равна `DEBUG`; файловый лог включён через `LOGGING_FILE_NAME`.

## Секреты

- В конфигурацию окружения секреты **не добавлялись**. `.env` (с `USER`/`PASSWORD` для Nexus) не коммитится
  (`.gitignore`). Значения секретов в отчёты/артефакты **не выводятся**.

## Итог валидации

- Переменные каталога `.env.example` не требуют изменений для диагностики (описание соответствует использованию).
- Диагностические переменные `LOGGING_LEVEL_NET_TYT_PROCESS_ENGINE` и `LOGGING_FILE_NAME` добавлены в
  `docker-compose.yml` (не в `.env.example`, т.к. они специфичны для стенда, а не для шаблона окружения).
- Очистка: стенд снят, временные файлы удалены; изменения конфигурации зафиксированы в `changes.md`.
