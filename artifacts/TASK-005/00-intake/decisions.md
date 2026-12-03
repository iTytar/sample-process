# TASK-005 — Решения

## DEC-001
- Дата: 2026-12-03
- Вопрос: Q-MAN-01 — каталог данных.
- Решение: каталож данных — `.data/` (с точкой), подкаталог на сервис (`.data/kafka`, `.data/h2/...`).
- Обоснование: выбор пользователя; единый скрытый каталог для всех данных сервисов. Требует добавить `.data/` в `.gitignore`.
- Влияние: compose-volume, `.gitignore`.

## DEC-002
- Дата: 2026-12-03
- Вопрос: Q-MAN-02 — режим Kafka.
- Решение: KRaft single-node (официальные образы `apache/kafka`), без Zookeeper.
- Обоснование: выбор пользователя; современный и более простой режим.
- Влияние: compose (брокер), версия образа.

## DEC-003
- Дата: 2026-12-03
- Вопрос: Q-MAN-03 — объём compose.
- Решение: инфраструктура (Kafka) + сервисы приложения (gateway, model, engine) через multi-stage Dockerfile для сборки образов.
- Обоснование: выбор пользователя; единый контур запуска.
- Влияние: Dockerfile, контекст сборки, compose.

## DEC-004
- Дата: 2026-12-03
- Вопрос: (нет, инженерное) — как работают файловые H2.
- Решение: сохранить дефолтные пути H2 из `application.yml` (`jdbc:h2:file:./data/h2/...`) без правок конфигов; в контейнерах рабочий каталог `/app`, и том монтируется `.data/h2/engine` → `/app/data/h2/engine` и `.data/h2/tasks` → `/app/data/h2/tasks`.
- Обоснование: не трогаем `src/main/**` и настройки сборки; дефолтные конфиги работают без изменений.
- Влияние: compose-тома, рабочая директория контейнеров.

## DEC-005 (по замечанию пользователя)
- Дата: 2026-12-03
- Вопрос: Q-MAN-04 — как собирать образы сервисов.
- Решение: отказаться от каталога `docker/` с Dockerfile; образ каждого сервиса собирается в его Maven-модуле через Jib (`com.google.cloud.tools:jib-maven-plugin:3.4.3`), образ `net.tyt.process/<module>:${project.version}`; `docker-compose.yml` ссылается на готовые образы по `image:` (без `build:`). Сборка: `./mvnw -B -pl <module> -am package jib:dockerBuild`.
- Обоснование: запрос пользователя «используй jib»; модуль самодостаточен для сборки образа.
- Влияние: pom-модули, docker-compose, удаление `docker/`.

## DEC-006
- Дата: 2026-12-03
- Вопрос: (нет, инженерное) — какой base-образ для Jib, чтобы работал healthcheck.
- Решение: Jib `<from>azul/zulu-openjdk-alpine:21-jre</from>` (Alpine-JRE содержит busybox-wget) и `<container><workingDirectory>/app</workingDirectory></container>`.
- Обоснование: distroless (default Jib) и `eclipse-temurin:21-jre` не содержат `wget` → healthcheck `CMD-SHELL wget` и `depends_on: service_healthy` не отработали бы (AC-02/AC-05). Alpine-JRE даёт busybox-wget; workdir=/app совпадает с томами H2 (DEC-004).
- Влияние: Jib-конфигурация модулей, healthcheck compose.

## DEC-007 (по эталону пользователя)
- Дата: 2026-12-03
- Вопрос: Q-MAN-05 — перестроить Jib по примеру `/home/region.cbr.ru/69tytaria/projects/ppod/oe-sodskb` (interplay-parent).
- Решение: Jib централизован в родительском `pom.xml` (pluginManagement): version 3.4.0, executions `docker-build`→`dockerBuild` (фаза `install`) и `registry-build`→`build` (фаза `deploy`, skip), конфиг `from=azul/zulu-openjdk-alpine:21-jre`, `to=<groupId>/<artifactId>` + тег `${project.version}`, `workingDirectory=/app`, `jvmFlags=-Xms256m -Xmx1g`, default skip=true; свойства `jib-plugin.version`, `jib.docker.skip=false`, `jib.registry.skip=true`. Модули-сервисы (gateway/model/engine) только активируют плагин `<skip>false</skip>`, без version и mainClass (Jib определяет mainClass из манифеста Spring Boot-репакета). `process-ui` Jib не объявляет.
- Обоснование: запрос пользователя; главное следствие — `mvn install` автоматически собирает образы в Docker-демон (dockerBuild на фазе install), поэтому `docker compose up` находит образы без ручного `jib:dockerBuild`.
- Влияние: корневой pom.xml, pom-модулей, workflow сборки/запуска.

## DEC-008
- Дата: 2026-12-03
- Вопрос: Q-DEVOPS-04 — падение kafka в docker-compose (`AccessDeniedException: /data/bootstrap.checkpoint.tmp`).
- Решение: в сервисе `kafka` в `docker-compose.yml` добавлен `user: "0:0"` (запуск от root). Образ `apache/kafka` при старте от root сам создаёт/приводит пользователя, выполняет `chown` `KAFKA_LOG_DIRS` и далее работает; bind-mount `./.data/kafka:/data` сохранён (DEC-001/FR-02), named-volume и sudo на хосте НЕ используются.
- Обоснование: bind-mount `./.data/kafka` на хосте принадлежит `root:root` (режим 755), а контейнер `apache/kafka` стартует как non-root `appuser` (uid 1000) → не может создать `bootstrap.checkpoint.tmp` при форматировании KRaft-стора. Sudo/chown на хосте недоступны (политика), named-volume нельзя (данные должны оставаться в `.data/`, DEC-001). Решение `user: "0:0"` без root на хосте и без named-volume подтверждено: после правки kafka → `Up (healthy)`, данные в `.data/kafka`, весь контур (gateway/model/engine) поднимается и отвечает `UP`.
- Влияние: `docker-compose.yml` (сервис kafka), healthcheck/depends_on остаются без изменений. Примечание: в этом образе процесс остаётся root (drop не происходит), поэтому `.data/kafka` остаётся root-owned, но запись работает.

## DEC-009
- Дата: 2026-12-03
- Вопрос: Q-DEVOPS-06 — DEF-001 (blocker, AC-03/AC-06): H2-файлы не попадают в `.data/`.
- Решение: в `docker-compose.yml` для `process-model` и `process-engine` монтировать РОДИТЕЛЬСКИЙ каталог
  `./.data/h2:/app/data/h2` (обе службы делят один каталог, пишут разные файлы `tasks.mv.db`/`engine.mv.db`).
  Старые монтирования на подкаталоги (`/.data/h2/tasks:/app/data/h2/tasks`, `/app/data/h2/engine`) удалены.
- Обоснование: H2 с URL `jdbc:h2:file:./data/h2/<name>` дописывает суффикс `.mv.db` к пути — файл создаётся
  в `/app/data/h2/<name>.mv.db`, т.е. в РОДИТЕЛЬСКОМ каталоге, а не в смонтированном подкаталоге `/.../<name>/`.
  Монтирование родителя помещает оба `.mv.db` в каталог данных `.data/h2/` (DEC-001/FR-05), данные переживают
  `docker compose down`/`up` (AC-06). Правка только compose; `src/main/**`/`application.yml` не менялись.
- Влияние: тома в compose (model, engine), DEC-001 подтверждён; данные в `.data/h2/tasks.mv.db`, `.data/h2/engine.mv.db`.

## DEC-010
- Дата: 2026-12-03
- Вопрос: Q-DEVOPS-07 — DEF-002 (major, AC-05): маршрут `/api/v1/**` gateway → process-model не работает (404).
- Решение: маршрут задан через внешний конфиг-файл `gateway-routes.yml`, подключаемый в `process-gateway`
  через `SPRING_CONFIG_ADDITIONAL_LOCATION=/config/gateway-routes.yml` и bind-mount
  `./gateway-routes.yml:/config/gateway-routes.yml:ro`. Правки `src/main/**`/`application.yml` не делались.
- Обоснование: Spring Cloud Gateway 2026 / Spring Boot 4.2 использует конфигурационный префикс маршрутов
  `spring.cloud.gateway.server.webflux.routes` (НЕ `spring.cloud.gateway.routes` — тот даёт пустой список
  `routes` в `gatewayProperties`). Поэтому ни `application.yml` (старый префикс), ни env-переопределение
  `SPRING_CLOUD_GATEWAY_ROUTES_0_*` не срабатывали (gateway отдавал собственный 404). Внешний файл с актуальным
  префиксом даёт корректную регистрацию маршрута: `curl localhost:8080/api/v1/tasks` → 200 с телом процесса-модели.
  Проверено через actuator `gatewayProperties.routes` (маршрут зарегистрирован) и фактический запрос (200).
- Влияние: добавлен файл `gateway-routes.yml` (корень), сервис `process-gateway` в compose (env + volume).
