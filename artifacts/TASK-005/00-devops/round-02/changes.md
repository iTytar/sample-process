# Изменения — TASK-005, DEV_OPS, round-02 (переработка: Jib вместо Dockerfile)

## Изменено
- **process-gateway/pom.xml** — в `<build><plugins>` после `spring-boot-maven-plugin` добавлен и расширен плагин Jib
  (`com.google.cloud.tools:jib-maven-plugin:3.4.3`): `to.image = ${project.groupId}/${project.artifactId}:${project.version}`,
  `from.image = azul/zulu-openjdk-alpine:21-jre`, `container.workingDirectory=/app`.
- **process-model/pom.xml** — то же (Jib, образ process-model, base azul/alpine, workdir /app).
- **process-engine/pom.xml** — то же (Jib, образ process-engine, base azul/alpine, workdir /app).
- **docker-compose.yml** — для process-gateway/process-model/process-engine блоки `build:` заменены на
  `image: ${PROJECT_GROUP:-net.tyt.process}/process-<mod>:${PROJECT_VERSION:-0.0.1-SNAPSHOT}`;
  header-комментарий обновлён (нет `docker compose build` для сервисов). Остальное (env, тома,
  healthcheck, depends_on, ports) не менялось.
- **.env.example** — добавлены `PROJECT_GROUP=net.tyt.process` и `PROJECT_VERSION=0.0.1-SNAPSHOT`.
- **.dockerignore** — уточнён комментарий: сборка через Jib берёт только `target/` модуля + базовый образ,
  контекст Jib отдельный; исключения для обычного Maven-билда сохранены.

## Доработка Jib (round-02 final — healthcheck)
- Base-образ заменён на `azul/zulu-openjdk-alpine:21-jre` (вместо дефолтного distroless).
  Обоснование: ни distroless, ни `eclipse-temurin:21-jre` не содержат `wget`; Alpine-JRE содержит busybox-wget,
  поэтому healthcheck `CMD-SHELL wget` в compose рабочий (AC-02/AC-05).
- Задан `container.workingDirectory=/app` — дефолтные пути H2 (./data/h2/...) раскрываются в
  /app/data/h2/..., совпадая с томами compose (DEC-004).

## Удаление (не выполнено — см. Q-DEVOPS-02)
- docker/Dockerfile.gateway, docker/Dockerfile.model, docker/Dockerfile.engine и каталог docker/ —
  **физически НЕ удалены**: у агента нет файлового delete-инструмента и shell запрещён.
  Файлы больше не используются (compose на них не ссылается), но остаются в дереве проекта.
  Требуется ручное удаление менеджером/пользователем.

## Декларированы образы Jib
- `net.tyt.process/process-gateway:0.0.1-SNAPSHOT`
- `net.tyt.process/process-model:0.0.1-SNAPSHOT`
- `net.tyt.process/process-engine:0.0.1-SNAPSHOT`

## Не изменено (по ограничениям)
- src/main/**, существующие application.yml — не трогались; подключаются через том/переменные окружения.
- pom.xml (корень) — не менялся; только три модульных POM получили Jib.
- Прочие части трёх модульных POM (dependencies, свойства, BOM process-engine) — не менялись.
