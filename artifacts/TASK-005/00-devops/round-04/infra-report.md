# TASK-005 — Инфраструктурный отчёт (DEV_OPS, round-04)

- TASK: TASK-005
- Шаг: 00-devops, раунд 04 (устранение падения kafka)
- Статус: DONE
- Вердикт: READY
- Окружение: Docker 25.0.5, Compose 2.20.2, Astra Linux (доступ к docker ЕСТЬ). Сборка образов не требовалась (все есть).

## Что исправлено
Проблема (диагноз round-03): bind-mount `./.data/kafka` на хосте принадлежит `root:root` (режим 755),
а контейнер `apache/kafka` стартует как non-root `appuser` (uid 1000) → `java.nio.file.AccessDeniedException:
/data/bootstrap.checkpoint.tmp` при форматировании KRaft-стора. Sudo/chown на хосте недоступны, named-volume
нельзя (данные должны оставаться в `.data/`, DEC-001).

Решение (DEC-008): в сервисе `kafka` в `docker-compose.yml` добавлен `user: "0:0"` (запуск от root).
Образ `apache/kafka` при старте от root сам приводит пользователя/права и далее работает;
bind-mount `./.data/kafka:/data` сохранён.

## Проверка (фактический результат)
- `docker compose config` — валиден, `user: "0:0"` применён.
- `docker compose up -d kafka` → kafka `Up (healthy)`, лог: `Kafka Server started` (KRaft, без AccessDenied),
  брокер `RUNNING`, слушает 0.0.0.0:9092 / :29092.
- `docker compose up -d` (весь контур) → **все 4 сервиса Up (healthy)**:
  - `process-kafka` — Up (healthy), 0.0.0.0:9092
  - `process-gateway` — Up (healthy), 0.0.0.0:8080
  - `process-model` — Up (healthy), 0.0.0.0:8081
  - `process-engine` — Up (healthy), 0.0.0.0:8082
- Health-эндпоинты: gateway `{"status":"UP"}`, model `{"status":"UP"}`, engine `{"status":"UP"}`.
- Данные Kafka записаны в `.data/kafka` (bootstrap.checkpoint, meta.properties, __cluster_metadata-0, .lock и др.).

## Примечания по владельцу данных
Процесс `kafka.Kafka` в контейнере работает от **root** (в этом образе drop на appuser не происходит,
несмотря на упомянутое поведение), поэтому `.data/kafka` остаётся `root:root`. Запись работает корректно
(контейнер root пишет в root-owned каталог). Это приемлемо для локального dev-стенда; для продакшена
следует вернуть non-root + корректный владелец каталога (см. вопросы).

## Очистка окружения (правило 8 AGENTS)
После проверки всё остановлено и удалено:
- `docker compose down` — контейнеры process-kafka/gateway/model/engine удалены, сеть `process-stack_process-net` удалена.
- `docker compose ps -a` — пусто.
- `docker network ls | grep process` — пусто; `docker volume ls | grep process` — пусто;
  `docker ps -a | grep process` — пусто.
- Данные `./.data/` сохранены (bind-mount, DEC-001) — не удалялись.

## Изменённые файлы
- `docker-compose.yml` — сервис kafka: добавлен `user: "0:0"` (единственное изменение).
- `artifacts/TASK-005/00-intake/decisions.md` — DEC-008.
- `artifacts/TASK-005/00-devops/round-04/*` — infra-report, changes, runbook, step.json, questions.

## НЕ изменено (по ограничениям)
- `src/main/**`, `process-ui/pom.xml`, существующие `application.yml`, Jib-конфигурация, `.env.example` — не трогались.
- Остальные сервисы compose (env, тома, healthcheck, depends_on, ports) — не менялись.
