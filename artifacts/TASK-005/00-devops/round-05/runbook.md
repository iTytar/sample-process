# Runbook — TASK-005, окружение (docker compose + Jib, round-05)

Образы сервисов собираются автоматически при `./mvnw install` (Jib dockerBuild на фазе install). Kafka — от root
(`user: "0:0"`, DEC-008). H2-тома — родительский каталог `.data/h2:/app/data/h2` (DEC-009). Маршрут gateway —
внешний конфиг `gateway-routes.yml` (DEC-010).

## 1. Собрать образы сервисов (из корня проекта)
```bash
./mvnw -B install
```
(образы уже собраны локально; сборка не обязательна для подъёма контура).

## 2. Поднять контур
```bash
cp .env.example .env      # опционально
docker compose up -d
```
Ожидаемо: все 4 сервиса `Up (healthy)`: kafka(9092), gateway(8080), model(8081), engine(8082).

## 3. Проверить
```bash
docker compose ps
for p in 8080 8081 8082; do echo -n "$p: "; curl -s localhost:$p/actuator/health; echo; done
# Маршрут gateway /api/v1/**, DEF-002 (DEC-010):
curl -s localhost:8080/api/v1/tasks          # -> 200, тело модели (а не 404)
# H2-данные в каталог данных, DEF-001 (DEC-009):
ls -la .data/h2/                             # tasks.mv.db, engine.mv.db
```

## 4. Создать задачу (проверка AC-06 / данных)
```bash
curl -s -X POST localhost:8081/api/v1/tasks -H 'Content-Type: application/json' -d '{"name":"t","urgency":"HIGH"}'
curl -s localhost:8081/api/v1/tasks          # totalElements:1
```

## 5. Остановить / перезапустить с сохранением данных
```bash
docker compose down       # данные в .data/ сохраняются (H2 -> .data/h2, kafka -> .data/kafka)
docker compose up -d      # данные на месте (AC-06)
docker compose down -v    # удалить тома (НЕ для сохранения .data/)
```

## 6. Данные
`.data/kafka`, `.data/h2/tasks.mv.db`, `.data/h2/engine.mv.db` (DEC-001, DEC-009). Каталог `.data/` в корне, исключён из git.

## Важно
- Для продакшена вернуть non-root для kafka + владельца `.data/kafka` (Q-DEVOPS-04/05), а маршрут gateway —
  в основной конфиг (или `spring.cloud.gateway.server.webflux` префикс) вместо внешнего файла.
