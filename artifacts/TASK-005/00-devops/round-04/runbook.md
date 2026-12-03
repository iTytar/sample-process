# Runbook — TASK-005, окружение (docker compose + Jib, round-04)

Образы сервисов собираются автоматически при `./mvnw install` (Jib `dockerBuild` привязан к фазе install).
Kafka теперь запускается от root (`user: "0:0"`, DEC-008) — бинд-маунт `.data/kafka` root-owned, решён
AccessDenied без sudo на хосте и без named-volume.

## 1. Собрать образы сервисов (из корня проекта)
```bash
./mvnw -B install
```
`install` выполняет Jib `dockerBuild` для process-gateway/process-model/process-engine (образ в Docker-демон).
Отдельно: `./mvnw -B -pl process-engine -am install`. `jib:dockerBuild` требует Docker-демон; `jib:build` — registry.
Примечание: образы уже собраны локально, сборка не обязательна для подъёма контура.

## 2. Поднять контур
```bash
cp .env.example .env      # опционально, переопределения
docker compose up -d
```
Ожидаемо: **все 4 сервиса `Up (healthy)`** (kafka 9092, gateway 8080, model 8081, engine 8082).

## 3. Проверить
```bash
docker compose ps
curl -s http://localhost:8080/actuator/health    # gateway
curl -s http://localhost:8081/actuator/health    # model
curl -s http://localhost:8082/actuator/health    # engine
docker compose logs --tail=50 kafka
```

## 4. Остановить
```bash
docker compose down       # данные в .data/ сохраняются
docker compose down -v    # удалить тома (НЕ для сохранения .data/)
```

## 5. Пересобрать после изменения исходников
```bash
./mvnw -B install
docker compose up -d
```

## 6. Данные
`.data/kafka` (root-owned, работает — контейнер root), `.data/h2/tasks`, `.data/h2/engine` (Jib-сервисы root).
Каталог `.data/` в корне (DEC-001), исключён из git.

## Важно
- Docker-демон нужен для `docker compose up` и `jib:dockerBuild`.
- Для продакшена вернуть non-root для kafka + корректный владелец `.data/kafka` (см. Q-DEVOPS-04/05).
