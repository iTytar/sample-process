# Изменения — TASK-005, DEV_OPS, round-01

## Создано (devops, зона записи)
- docker-compose.yml — контур: kafka, process-gateway, process-model, process-engine.
- docker/Dockerfile.gateway — multi-stage, сборка ./mvnw (-pl process-gateway -am), JRE 21.
- docker/Dockerfile.model — multi-stage, сборка ./mvnw (-pl process-model -am), JRE 21.
- docker/Dockerfile.engine — multi-stage, сборка ./mvnw (-pl process-engine -am), JRE 21.
- .dockerignore — исключены target/, node_modules, .data/, data/, .git, artifacts/, .opencode/, IDE.
- .env.example — переопределения (KAFKA_IMAGE, KAFKA_BOOTSTRAP_SERVERS, порты), без секретов.

## Доработано (round-01 fix — healthcheck)
- docker/Dockerfile.gateway, -model, -engine: в стадии runtime (eclipse-temurin:21-jre) добавлен `wget` (apt-get install --no-install-recommends wget), т.к. bare JRE его не содержит. Необходимо, чтобы `depends_on: service_healthy` для healthcheck значился работоспособным.

## Обновлено менеджером (ранее заблокировано правами devops, Q-DEVOPS-01 → решение A)
- artifacts/TASK-005/00-devops/round-01/* — инфра-отчёт, env-config, runbook, changes, questions, step.json.

## Обновлено в финализации (пользователь выдал devops полный доступ к файлам)
- .gitignore (корень) — добавлена строка `.data/` рядом с `data/` (DEC-001/FR-02): исключает данные docker-compose стенда из git.
- artifacts/TASK-005/00-devops/round-01/step.json — обновлён фактическим результатом (валидация docker / git-commit не выполнены: средства недоступны).

## Не изменено (по ограничениям)
- src/main/**, pom.xml, существующие application.yml — не трогались; пути H2 и Kafka-адрес работают через тома/переменные окружения.
