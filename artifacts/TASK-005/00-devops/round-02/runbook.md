# Runbook — TASK-005, окружение (docker compose + Jib, round-02)

Образы сервисов собираются в их Maven-модулях через Jib (без Dockerfile).
`jib:dockerBuild` собирает образ в локальный Docker-демон (нужен работающий Docker).
`jib:build` собирает и пушит в registry (нужен registry + доступ).

## 1. Собрать образы сервисов (из корня проекта)
```bash
./mvnw -B -pl process-gateway -am package jib:dockerBuild
./mvnw -B -pl process-model  -am package jib:dockerBuild
./mvnw -B -pl process-engine -am package jib:dockerBuild
```
(`-am` подтягивает родительский pom и зависимые модули; `package` собирает jar — он нужен Jib.)
Образы: `net.tyt.process/process-gateway:0.0.1-SNAPSHOT`, `.../process-model:...`, `.../process-engine:...`.
Для публикации в registry: замените `jib:dockerBuild` на `jib:build` (и укажите registry в `to.image`).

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

## 4. Пересобрать образ после изменения исходников
```bash
./mvnw -B -pl process-engine -am package jib:dockerBuild   # пример для engine
docker compose up -d                                      # перезапуск с новым образом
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

## 7. Данные
`.data/kafka`, `.data/h2/tasks`, `.data/h2/engine` — постоянный каталог в корне (DEC-001).

## Примечания
- Базовый образ Jib — `azul/zulu-openjdk-alpine:21-jre` (Alpine-JRE, содержит busybox-wget): healthcheck в compose
  (`CMD-SHELL wget http://localhost:<port>/actuator/health`) рабочий (AC-02/AC-05). Рабочий каталог `/app`
  задан через `container.workingDirectory` — тома H2 `.data/h2/<mod> -> /app/data/h2/<mod>` согласованы (DEC-004).
- `jib:dockerBuild` собирает образ в локальный **Docker-демон** (нужен работающий Docker);
  `jib:build` собирает и публикует в **registry** (нужен registry + доступ).
- `docker compose config`/`up` и `jib:dockerBuild` **не выполнялись** в этом окружении (docker недоступен).
