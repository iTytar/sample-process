# Infra-report: TASK-013, devops round-01 (T-05, DEC-004)

Дата: 2026-12-20. Роль: devops. Шаг: DEV_OPS (микро-задача T-05).

## 1. Что изменил

- `docker-compose.yml` — сервис `process-model`, блок `environment`, **ровно 1 строка**:

  ```yaml
  PROCESS_MODEL_ENGINE_BASE_URL: http://process-engine:8082
  ```

  Место: сразу после `KAFKA_BOOTSTRAP_SERVERS` (внутренний адрес брокера).
  Основание: ADR-001 (TASK-013) — «в Docker — `http://process-engine:8082`, одна
  строка в `docker-compose.yml`»; DEC-004; tasks.md T-05.

  0 extra-изменений: остальные сервисы/блоки compose не тронуты (git diff по
  `docker-compose.yml` в раунде — только эта строка; см. changes.md, раздел 3).

## 2. Проверка валидности

| Проверка | Команда | Результат |
|---|---|---|
| Валидность compose (статическая, без подъёма стенда) | `docker compose config --quiet` | **OK** (EXIT=0) |
| Env видна в рендерен-конфиге | `docker compose config \| grep PROCESS_MODEL_ENGINE_BASE_URL` | строка на месте у `process-model` (стр. 126 рендера): `PROCESS_MODEL_ENGINE_BASE_URL: http://process-engine:8082` |
| Разбор YAML / структура | `docker compose config` | без ошибок, все 4 сервиса (`kafka`, `process-model`, `process-engine`, `process-gateway`) + сеть `process-net` |

Поднять/перезапустить контейнеры **не требовалось и не делалось** (по указанию
менеджера): стенд работает на старом образе process-model, новый образ с кодом
TASK-013 будет собран отдельно (runbook.md).

## 3. Текущее состояние окружения (наблюдение, без изменений)

| Компонент | Версия |
|---|---|
| Java (хост) | 25.0.3 LTS |
| Maven (wrapper `./mvnw`) | 3.9.16 |
| Docker | 25.0.5 |
| Docker Compose | 2.20.2 |

Docker-стенд `process-stack` (на момент раунда):

| Объект | Состояние |
|---|---|
| `process-kafka` (apache/kafka:3.9.1) | **Stopped** (Exited 143, остановлен до начала раунда) |
| `process-model` (net.tyt.process/process-model:0.0.1-SNAPSHOT) | **Stopped** (то же) |
| `process-engine` (net.tyt.process/process-engine:0.0.1-SNAPSHOT) | **Stopped** (то же) |
| `process-gateway` (net.tyt.process/process-gateway:0.0.1-SNAPSHOT) | **Stopped** (то же) |
| Сеть `process-stack_process-net` | существует |
| Вolumes compose | не используются (bind-mount `./.data/*`, DEC-001) |

Примечание: в `docker ps` (активные) процесс-контейнеров нет — стенд к началу
раунда был остановлен (53 мин назад). На валидность compose это не влияет
(проверка статическая). Контейнеры **не поднимал и не трогал**.

Переменные окружения: `.env`/`.env.example` — без изменений; секретов в
конфигурации стенда нет (NFR-03). Новая переменная — публичный (не-секретный)
адрес сервиса внутри сети compose.
