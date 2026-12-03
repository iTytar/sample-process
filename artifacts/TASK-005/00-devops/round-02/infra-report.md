# TASK-005 — Инфраструктурный отчёт (DEV_OPS, round-02)

- TASK: TASK-005
- Шаг: 00-devops, раунд 02 (переработка по замечанию пользователя)
- Статус: DONE (код/конфиг) / ограничение: физическое удаление `docker/` и запуск валидации недоступны (см. ниже)
- Вердикт: READY
- Окружение: Java 21, Maven wrapper ./mvnw. **Docker/`docker compose` и shell НЕДОСТУПНЫ** — запуск `jib:dockerBuild`, `docker compose config/up` не выполнялись.

## Причина переработки (замечание пользователя, round-02)
Пользователь: «зачем каталог docker. image должна собираться в модуле. используй jib».
Убраны отдельные Dockerfile; образ каждого сервиса собирается в его Maven-модуле через Jib
(`com.google.cloud.tools:jib-maven-plugin`); docker-compose подключает готовые образы по имени (`image:`),
блоков `build:` больше нет.

## Образы Jib (декларированы в compose)
| Сервис | Образ (image:) | Как собирается |
|---|---|---|
| process-gateway | `net.tyt.process/process-gateway:0.0.1-SNAPSHOT` | `./mvnw -pl process-gateway jib:dockerBuild` |
| process-model | `net.tyt.process/process-model:0.0.1-SNAPSHOT` | `./mvnw -pl process-model jib:dockerBuild` |
| process-engine | `net.tyt.process/process-engine:0.0.1-SNAPSHOT` | `./mvnw -pl process-engine jib:dockerBuild` |

Имя образа в compose собирается из `PROJECT_GROUP`/`PROJECT_VERSION` (defaults: `net.tyt.process`/`0.0.1-SNAPSHOT`),
совпадая с `to.image = ${project.groupId}/${project.artifactId}:${project.version}` из Jib-конфига POM модулей.

## Kafka (без изменений)
KRaft single-node, `apache/kafka:3.9.1`, двойной listener INTERNAL (kafka:29092) / EXTERNAL (localhost:9092),
токены/тома `.data/kafka`, healthcheck. Инфраструктура осталась как в round-01.

## Создано/изменено
- `process-gateway/pom.xml`, `process-model/pom.xml`, `process-engine/pom.xml` — добавлен плагин Jib (см. changes.md).
- `docker-compose.yml` — `build:` заменены на `image:` для трёх сервисов; header-комментарий обновлён.
- `.env.example` — добавлены `PROJECT_GROUP`, `PROJECT_VERSION`.
- `.dockerignore` — уточнён комментарий (контекст Jib отдельный; обычный Maven-билд сохранён).

## Ограничения / риски
- **Docker и shell недоступны** в окружении агента: `jib:dockerBuild`, `docker compose config/up` и валидация запуском **не выполнялись** (требуют машины с Docker-демоном / registry для `jib:build`).
- **Удаление `docker/` (Dockerfile.gateway/model/engine) физически не выполнено** — у агента нет файлового delete-инструмента, shell запрещён (permission denied). Файлы Dockerfile больше не используются (compose на них не ссылается) — требуется ручное удаление (Q-DEVOPS-02).

## Доработка Jib (healthcheck, round-02 final)
- Base-образ для всех трёх сервисов — `azul/zulu-openjdk-alpine:21-jre` (Jib `<from>`): Alpine-JRE **содержит busybox-wget** → healthcheck `CMD-SHELL wget` в compose рабочий (AC-02/AC-05). Выбор обоснован тем, что ни distroless, ни `eclipse-temurin:21-jre` не содержат `wget` без доустановки.
- `<container><workingDirectory>/app</workingDirectory>`: дефолтные пути H2 `./data/h2/...` раскрываются в `/app/data/h2/...` — совпадает с томами compose (DEC-004).
- Compose тома и healthcheck (порты 8080/8081/8082, `wget -qO- http://localhost:<port>/actuator/health`) — без изменений и согласованы.
