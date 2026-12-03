# TASK-005 — Инфраструктурный отчёт (DEV_OPS, round-01)

- TASK: TASK-005
- Шаг: 00-devops, раунд 01
- Статус: DONE (+ финализация)
- Вердикт: READY (+ доработка healthcheck, см. round-01 fix)
- Окружение: Java 21, Maven wrapper ./mvnw. **Docker/docker-compose НЕДОСТУПНЫ** — `docker compose config/up` не выполнялись; git-commit не выполнен (shell недоступен).

## Развёрнуто
- `docker-compose.yml` — контур: kafka (KRaft single-node), process-gateway (8080), process-model (8081), process-engine (8082).
- Kafka: двойной listener INTERNAL (kafka:29092) / EXTERNAL (localhost:9092), официальный образ `apache/kafka:3.9.1`, тома `.data/kafka`.
- Тома: `.data/kafka`, `.data/h2/tasks` (→ /app/data/h2/tasks), `.data/h2/engine` (→ /app/data/h2/engine).
- Сеть: bridge `process-net`. Зависимости через healthcheck (NFR-02).
- Секретов нет (NFR-03); конфигурация через переменные окружения/defaults.

## Валидация сбора
- `docker compose config` — НЕ выполнялся (docker недоступен). Файлы созданы и проверены чтением менеджером.
- Healthcheck-доработка (round-01 fix): в runtime-образы добавлен `wget` (см. изменения), т.к. bare `eclipse-temurin:21-jre` его не содержит.

## Файлы
- docker-compose.yml, docker/Dockerfile.gateway, docker/Dockerfile.model, docker/Dockerfile.engine, .dockerignore, .env.example

## Ограничения
- docker недоступен → фактический запуск/проверка контура не выполнялись; требуют прогона на машине с docker (см. runbook).
- git-commit не выполнен: git CLI недоступен в окружении агента (shell denied) — подготовить коммит `TASK-005: DEV_OPS round-01` вручную/менеджером (`git push` запрещён).
- `.gitignore` (добавлен `.data/`) и artifacts сохранены: начально менеджером (Q-DEVOPS-01 → решение A), в финализации devops получил полный доступ и обновил сам.

## Открытые вопросы
- Q-DEVOPS-01 → решён (вариант A): менеджер сохранил артефакты и `.data/` в .gitignore. Вопросов к пользователю нет.
