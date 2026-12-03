# TASK-005 — Дефекты (03-testing, round-02)

## Статус ранее выявленных дефектов

### DEF-001 — ЗАКРЫТ (verified)
- **Severity:** blocker | **Критерий:** AC-03, AC-06
- **Решение (DEV_OPS round-05, DEC-009):** тома `process-model`/`process-engine` монтируют родительский
  каталог `./.data/h2:/app/data/h2`.
- **Независимая проверка:** `tasks.mv.db` (28672 B) и `engine.mv.db` (294912 B) присутствуют на хосте в
  `.data/h2/`, не пустые. После `docker compose down` файлы остались на месте; после повторного `up` обе
  созданные задачи (`via-gateway-r2`, `persist-check-5`, `totalElements:2`) сохранены. **AC-03 и AC-06 PASS.**

### DEF-002 — ЗАКРЫТ (verified)
- **Severity:** major | **Критерий:** AC-05
- **Решение (DEV_OPS round-05, DEC-010):** внешний конфиг `gateway-routes.yml` подключается в
  `process-gateway` через `SPRING_CONFIG_ADDITIONAL_LOCATION=/config/gateway-routes.yml` +
  bind-mount `:ro`.
- **Независимая проверка:** `GET localhost:8080/api/v1/tasks` → HTTP 200 с телом модели (в round-01 был
  404 от самого gateway); `POST localhost:8080/api/v1/tasks` через gateway → HTTP 201, задача создана и
  видна в модели. **AC-05 PASS.**

## Новые дефекты
Новых дефектов в round-02 **не выявлено**.
