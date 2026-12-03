# Отчёт о сдаче — TASK-005 (DELIVERY, итог)

## Что реализовано
Единый контур `docker-compose.yml` (корень):
- **kafka** (KRaft single-node, apache/kafka:3.9.1, 9092/29092) — `user:0:0` (DEC-008) для записи в `.data/kafka` без sudo.
- **process-gateway** (8080) → UI + маршрут `/api/v1/**` → process-model (DEC-010, `gateway-routes.yml` + `SPRING_CONFIG_ADDITIONAL_LOCATION`).
- **process-model** (8081) — JPA + файловый H2, тома `./.data/h2:/app/data/h2` (DEC-009).
- **process-engine** (8082) — Camunda + Kafka-продюсер, `KAFKA_BOOTSTRAP_SERVERS=kafka:29092`.

Образы собираются в модулях через **Jib** (родитель `pluginManagement`, dockerBuild на фазе `install`).

## Как запустить
```bash
./mvnw -B -DskipTests install   # собрать образы (Jib @ install)
docker compose up -d            # поднять контур
curl -s localhost:8081/actuator/health   # model
curl -s localhost:8082/actuator/health   # engine
curl -s localhost:8080/actuator/health   # gateway
docker compose down             # остановить (данные в .data/ сохраняются)
```

## Критерии приёмки — 6/6 ✅ (tester round-02, PASS)
| AC | Результат |
|---|---|
| AC-01 config валиден | ✅ |
| AC-02 все контейнеры Up/healthy | ✅ |
| AC-03 данные в `.data/` (H2 .mv.db, kafka) | ✅ |
| AC-04 Kafka + топик `task-events` + события | ✅ |
| AC-05 health 8080/8081/8082 + маршрут gateway + UI | ✅ |
| AC-06 данные переживают down/up | ✅ |

## Дефекты
- DEF-001 (H2 в .data/, сохранность) — **закрыт (verified)**.
- DEF-002 (маршрут /api/v1 через gateway) — **закрыт (verified)**.
- Новых дефектов: нет.

## Очистка окружения (правило 8)
Критерии очистки и результат (подтверждено тестировщиком и devops):
- Контейнеры: `docker compose ps -a` пусто; `docker ps -a | grep process` — 0.
- Сеть `process-stack_process-net` удалена; `docker network ls | grep process` — 0.
- Тома: `docker volume ls | grep process` — 0 (использовались только bind-mount).
- Каталог данных **`.data/` сохранён** (DEC-001) — содержит `tasks.mv.db`, `engine.mv.db`, данные kafka (не мусор).
- Временные диагностические контейнеры удалены. Фоновых сервисов не осталось.

## Артефакты
- `artifacts/TASK-005/00-intake/`, `00-devops/round-01..05/`, `03-testing/round-01/` (FAIL) и `round-02/` (PASS), `04-delivery/` (итог), `manifest.json`, `history.md`.
- Решения DEC-001..010.

## Открытые вопросы / ограничения
- git-коммит не выполнен автоматически (правило: коммитит менеджер; `git push` — только по указанию пользователя); выполнить: `git add -A && git commit -m "TASK-005: DELIVERY (окончательно)"`.
- Kafka работает от root (DEC-008) — приемлемо для dev; вопрос для прод-окружения (Q-DEVOPS-04/05).
