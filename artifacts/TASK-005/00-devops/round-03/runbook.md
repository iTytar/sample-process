# Runbook — TASK-005, окружение (docker compose + Jib, round-03)

Образы сервисов собираются автоматически при `./mvnw install` (Jib `dockerBuild` привязан к фазе install
в pluginManagement корневого pom.xml). `docker compose up` поднимает контур с этими образами.

## 1. Собрать образы сервисов (из корня проекта)
```bash
./mvnw -B install
```
При `install` для модулей process-gateway/process-model/process-engine выполняется Jib `dockerBuild`
(образ создаётся в локальном Docker-демоне). Для отдельных модулей:
```bash
./mvnw -B -pl process-engine -am install      # только engine (+ зависимости)
```
Примечания:
- `jib.registry.skip=true` — на `deploy` образы не публикуются (registry не используем).
- `jib:dockerBuild` требует работающий **Docker-демон**; `jib:build` — registry.
- `-am` подтягивает родителя и зависимые модули (например, process-ui для gateway).

## 2. Поднять контур
```bash
cp .env.example .env      # опционально, переопределения
docker compose up -d
```

## 3. Остановить
```bash
docker compose down       # данные в .data/ сохраняются
docker compose down -v    # удалить тома (НЕ для сохранения .data/)
```

## 4. Пересобрать после изменения исходников
```bash
./mvnw -B install
docker compose up -d
```

## 5. Логи / статус
```bash
docker compose ps
docker compose logs -f process-engine
docker compose logs -f kafka
```

## 6. Проверка здоровья
```bash
curl -s http://localhost:8080/actuator/health    # gateway
curl -s http://localhost:8081/actuator/health    # model
curl -s http://localhost:8082/actuator/health    # engine
docker compose exec kafka /opt/kafka/bin/kafka-topics.sh --list --bootstrap-server kafka:29092
```
Healthcheck в compose построен на `wget` (base-образ `azul/zulu-openjdk-alpine:21-jre` содержит busybox-wget).

## 7. Данные
`.data/kafka`, `.data/h2/tasks`, `.data/h2/engine` — постоянный каталог в корне (DEC-001).

## Ограничение
`docker compose config`/`up` и `jib:dockerBuild` **не выполнялись** в этом окружении (docker недоступен).
