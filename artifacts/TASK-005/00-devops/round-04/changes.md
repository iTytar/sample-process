# Изменения — TASK-005, DEV_OPS, round-04 (устранение падения kafka)

## Изменено
- **docker-compose.yml** — в сервис `kafka` (под `image`/`container_name`, перед `ports`) добавлен `user: "0:0"`.
  Это единственное изменение в этом раунде.

## Обоснование (DEC-008)
- Bind-mount `./.data/kafka` root-owned (755), контейнер apache/kafka стартует как non-root uid 1000 →
  `AccessDeniedException: /data/bootstrap.checkpoint.tmp`.
- `user: "0:0"` запускает контейнер от root; образ при старте от root сам приводит пользователя/права,
  chown'ит KAFKA_LOG_DIRS и работает; bind-mount `./.data/kafka:/data` сохранён (DEC-001/FR-02).
- Решение без sudo на хосте и без named-volume (данные остаются в `.data/`).

## Проверено (факт)
- `docker compose config` — валиден.
- kafka → `Up (healthy)`; лог `Kafka Server started`.
- Полный контур `docker compose up -d` → **все 4 сервиса Up (healthy)**; health `{"status":"UP"}` на 8080/8081/8082.
- Данные в `.data/kafka` записаны.

## Не изменено
- `src/main/**`, `process-ui/pom.xml`, существующие `application.yml`, Jib-конфигурация, `.env.example` — не трогались.
- Остальные сервисы compose — не менялись.

## Очистка (правило 8)
- `docker compose down` — контейнеры и сеть удалены; `docker compose ps -a` пусто, нет process-контейнеров/сетей/томов.
- Данные `./.data/` сохранены.
