# TASK-005 — Инфраструктурный отчёт (DEV_OPS, round-03)

- TASK: TASK-005
- Шаг: 00-devops, раунд 03 (перестройка Jib по эталону oe-sodskb)
- Статус: DONE (конфигурация). Ограничение: docker/shell недоступны — сборка/запуск не выполнялись.
- Вердикт: READY
- Окружение: Java 21, Maven wrapper ./mvnw. Docker и shell НЕДОСТУПНЫ.

## Проблема (причина round-03)
Пользователь: `docker compose up` не может найти образы сервисов, т.к. compose ссылается на Jib-образы,
которые не собираются автоматически. В round-02 Jib-конфиг был инлайновым в модулях и НЕ привязан к фазе
Maven-сборки, поэтому образы не появлялись без явного вызова `jib:dockerBuild`.

## Решение (эталон oe-sodskb / interplay-parent)
Jib перенесён в `pluginManagement` корневого `pom.xml` с привязкой к фазам Maven:
- `docker-build` (`goal dockerBuild`) привязан к фазе **install** → образ собирается автоматически при `./mvnw install`.
- `registry-build` (`goal build`) привязан к фазе **deploy** и пропускается (`jib.registry.skip=true`) — registry не используем.
- `<skip>true</skip>` по умолчанию в pluginManagement: build только для модулей, объявляющих `<skip>false</skip>`.
- `from=azul/zulu-openjdk-alpine:21-jre` (busybox-wget → healthcheck AC-02/AC-05), `to=<groupId>/<artifactId>:<version>`,
  `workingDirectory=/app` (DEC-004), `jvmFlags=-Xms256m -Xmx1g`.

В модулях `process-gateway/process-model/process-engine` Jib объявлен минимально:
```xml
<plugin>
  <groupId>com.google.cloud.tools</groupId>
  <artifactId>jib-maven-plugin</artifactId>
  <configuration><skip>false</skip></configuration>
</plugin>
```
`mainClass` НЕ задаётся — Jib определяет главный класс автоматически из манифеста Spring Boot-репакета
(замечание пользователя: «явно указывать main class не нужно»).

## Итоговые образы (совпадают с compose)
- `net.tyt.process/process-gateway:0.0.1-SNAPSHOT`
- `net.tyt.process/process-model:0.0.1-SNAPSHOT`
- `net.tyt.process/process-engine:0.0.1-SNAPSHOT`

## Согласованность с docker-compose
- Compose: `image: ${PROJECT_GROUP:-net.tyt.process}/process-<mod>:${PROJECT_VERSION:-0.0.1-SNAPSHOT}`.
- Jib `to`: `<project.groupId>/<project.artifactId>:<project.version>` = `net.tyt.process/process-<mod>:0.0.1-SNAPSHOT`.
- Совпадают. `PROJECT_VERSION=0.0.1-SNAPSHOT` зафиксирован в `.env.example`.

## Изменённые файлы
- `pom.xml` (корень, process-parent) — properties + pluginManagement Jib.
- `process-gateway/pom.xml`, `process-model/pom.xml`, `process-engine/pom.xml` — минимальный Jib (`skip=false`), без version/mainClass.

## Ограничения
- Docker и shell недоступны: `jib:dockerBuild`, `docker compose config/up` и валидация запуском **не выполнялись**.
- `src/main/**`, `process-ui/pom.xml`, существующие `application.yml` — не тронуты.
