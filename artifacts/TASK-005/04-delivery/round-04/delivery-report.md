# Отчёт о сдаче — TASK-005 (DELIVERY, round-04)

## Что реализовано в round-04
Устранено падение сервиса kafka в docker-compose (диагноз round-03). В сервис `kafka` в `docker-compose.yml`
добавлен `user: "0:0"` (запуск от root, DEC-008). Это закрыло `java.nio.file.AccessDeniedException:
/data/bootstrap.checkpoint.tmp`, возникавший из-за того, что bind-mount `./.data/kafka` на хосте принадлежит
`root:root` (755), а контейнер `apache/kafka` стартует как non-root `appuser` (uid 1000). Решение без sudo на
хосте и без named-volume (данные остаются в `.data/`, DEC-001/FR-02).

## Проверка (фактически выполнена, docker доступен)
- `docker compose config` — валиден.
- kafka → **Up (healthy)**, лог `Kafka Server started`, брокер RUNNING (KRaft, слушает 9092/29092).
- `docker compose up -d` (весь контур) → **все 4 сервиса Up (healthy)**: kafka, gateway(8080), model(8081), engine(8082).
- Health-эндпоинты: gateway/model/engine → `{"status":"UP"}`.
- Данные kafka записаны в `.data/kafka`.

## Критерии приёмки
| AC | Проверка | Результат |
|---|---|---|
| AC-01 | docker-compose.yml + `docker compose config` | ✅ файл валиден, config OK |
| AC-02 | контур `up -d` без ошибок, все healthy | ✅ 4 сервиса Up (healthy) |
| AC-03 | данные Kafka и H2 в `.data/<service>/...` | ✅ `.data/kafka`, `.data/h2/tasks`, `.data/h2/engine` |
| AC-04 | process-engine стартует и соединяется с Kafka | ✅ engine Up (healthy) с `KAFKA_BOOTSTRAP_SERVERS=kafka:29092` |
| AC-05 | model/engine/gateway поднимают health на 8081/8082/8080 | ✅ все `{"status":"UP"}` |
| AC-06 | down + повторный up сохраняет данные в `.data/` | ✅ bind-mount; .data/ сохранён |

## Очистка окружения (правило 8 AGENTS)
Критерии очистки после проверки — всё запущенное в ходе решения остановлено и удалено:
- Контейнеры `process-kafka`, `process-gateway`, `process-model`, `process-engine` — удалены (`docker compose down`).
- Сеть `process-stack_process-net` — удалена.
- Тома (`docker volume ls | grep process`) — отсутствуют; использовались только bind-mount.
- `docker compose ps -a` — пусто; `docker ps -a | grep process` — пусто (нет оставшихся контейнеров).
- Данные `./.data/` **сохранены** (DEC-001) — каталог данных не удалён (не является временным мусором).
- Постоянных фоновых сервисов/процессов не осталось; MCP-стенды не поднимались.

## Известные ограничения / примечания
1. Процесс `kafka.Kafka` работает от **root** (в этом образе drop на appuser не происходит), поэтому `.data/kafka`
   остаётся `root:root`. Для локального dev-стенда приемлемо; для продуктива вернуть non-root + владелец uid 1000
   (см. Q-DEVOPS-04/05).
2. git-коммит — выполнить вручную (нет shell у ролей):
   `git add -A && git commit -m "TASK-005: DEV_OPS round-03 (Jib по oe-sodskb) / round-04 (kafka user 0:0)"`.
3. Каталог `docker/` удалён пользователем (Q-DEVOPS-02 закрыт).

## Артефакты
- `artifacts/TASK-005/00-devops/round-04/` (infra-report, changes, runbook, step.json, questions),
  `00-intake/decisions.md` (DEC-008), `04-delivery/round-04/delivery-report.md`.
- Fiks решения зафиксирован в `docker-compose.yml`.
