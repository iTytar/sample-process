# Отчёт о сдаче — TASK-005 (DELIVERY, round-05)

## Что реализовано в round-05
Закрыты два дефекта по результатам тестирования (03-testing round-01):

**DEF-001 (blocker, AC-03/AC-06) — H2-файлы не сохраняются в `.data/` (DEC-009).**
Причина: H2 с URL `jdbc:h2:file:./data/h2/<name>` дописывает `.mv.db` — файл создаётся в `/app/data/h2/<name>.mv.db`
(родительский каталог), а не в смонтированном подкаталоге. Исправление: `process-model` и `process-engine`
монтируют РОДИТЕЛЬСКИЙ каталог `./.data/h2:/app/data/h2`; данные остаются в `.data/` (DEC-001) и переживают
`down`/`up`.

**DEF-002 (major, AC-05) — маршрут gateway `/api/v1/**` → process-model не работает (DEC-010).**
Причина: Spring Cloud Gateway 2026 / Boot 4.2 использует префикс `spring.cloud.gateway.server.webflux.routes`
(не `spring.cloud.gateway.routes`); env-переопределение индекса `routes[0]` не регистрировало маршрут.
Исправление: внешний конфиг `gateway-routes.yml` (корень) через `SPRING_CONFIG_ADDITIONAL_LOCATION` +
bind-mount в `process-gateway` — без правок `src/main/**`/`application.yml`.

## Как собрать и запустить
```bash
./mvnw -B install                # образы собираются (Jib dockerBuild на install)
docker compose up -d             # контур поднимается
docker compose ps                # все 4 сервиса Up (healthy)
# Маршрут gateway:
curl -s localhost:8080/api/v1/tasks   # 200 (тело модели)
# Данные H2:
ls -la .data/h2/                      # tasks.mv.db, engine.mv.db
docker compose down                   # остановить (данные в .data/ сохраняются)
```

## Критерии приёмки
| AC | Проверка | Результат |
|---|---|---|
| AC-01 | `docker compose config` валиден | ✅ PASS |
| AC-02 | `up -d` без ошибок, все `Up/healthy` | ✅ kafka, gateway, model, engine — Up (healthy) |
| AC-03 | Данные Kafka и H2 в `.data/<service>/...` | ✅ `.data/kafka`; `.data/h2/tasks.mv.db`, `.data/h2/engine.mv.db` (DEF-001 закрыт) |
| AC-04 | engine стартует, `KAFKA_BOOTSTRAP_SERVERS` из compose | ✅ engine Up (healthy) с `kafka:29092` |
| AC-05 | model/engine/gateway health + маршрут gateway | ✅ health UP на 8081/8082/8080; `curl 8080/api/v1/tasks` → 200 (DEF-002 закрыт) |
| AC-06 | down + up сохраняет данные в `.data/` | ✅ задача `persist-check-5` сохранена (totalElements:1 после перезапуска) (DEF-001 закрыт) |

**Все AC-01..06 — ✅ PASS.** DEF-001 и DEF-002 закрыты.

## Очистка окружения (правило 8 AGENTS)
После проверок всё запущенное остановлено и удалено:
- `docker compose down` — контейнеры process-kafka/gateway/model/engine удалены, сеть `process-stack_process-net` удалена.
- `docker compose ps -a` — пусто (0 строк сервисов).
- `docker ps -a | grep process` — 0 контейнеров; диагностические контейнеры (pg-diag) удалены.
- `docker network ls | grep process` — 0; `docker volume ls | grep process` — 0 (использовались только bind-mount).
- Данные `./.data/` (kafka, h2) **сохранены** — это данные приложения (DEC-001), не временный мусор.

## Примечания
- kafka запускается от root (`user: "0:0"`, DEC-008); `.data/kafka` остаётся root-owned — приемлемо для dev, для
  продакшена вернуть non-root (Q-DEVOPS-04/05).
- Маршрут gateway задан внешним файлом (DEC-010) — для продакшена перенести в основной конфиг с
  префиксом `spring.cloud.gateway.server.webflux.routes`.

## Артефакты
- `00-intake/decisions.md` — DEC-009, DEC-010.
- `00-devops/round-05/` — infra-report, changes, runbook, step.json, questions-to-manager.md.
- `04-delivery/round-05/delivery-report.md`.
