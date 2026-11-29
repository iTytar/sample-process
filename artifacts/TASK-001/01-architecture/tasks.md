# Задачи разработки — TASK-001, round-01

Порядок и зависимости: T-01 → T-02 → (T-03, T-04, T-05 — параллельно) → T-06 → T-07.
Все команды выполняются **из корня проекта** (NFR-05). После T-02 использовать `./mvnw`.

## T-01: Инициализация git-репозитория (DEC-008)

- Зависимости: —
- Действия: в корне `/home/region.cbr.ru/69tytaria/projects/github/sample-process`:
  - `git init -b main`;
  - проверить `git config user.name` и `git config user.email`.
- Критерии готовности:
  - `git status` → `On branch main` (репозиторий существует);
  - `user.name`/`user.email` заданы и зафиксированы в `changes.md`.
  - Если не заданы — **не выдумывать**: зафиксировать и оформить вопрос
    менеджеру (Q-DEV-NN), т.к. без них коммиты менеджера невозможны.
- Тесты: не требуются.
- AC: процессное (DEC-006/DEC-008), к приёмке напрямую не относится.

## T-02: Корневой pom, .gitignore, Maven Wrapper

- Зависимости: T-01
- Действия: создать `pom.xml` (по design.md §7: parent
  `spring-boot-starter-parent:4.2.0`, `net.tyt.process:process-parent:0.0.1-SNAPSHOT`,
  packaging `pom`, ровно 4 модуля, `java.version=21`, surefire/failsafe),
  `.gitignore` (design.md §10), Maven Wrapper (design.md §9:
  `mvn -N wrapper:wrapper -Dmaven=3.9.16 -Dtype=only-script`).
- Критерии готовности:
  - `./mvnw -B -N validate` → BUILD SUCCESS;
  - в корне присутствуют `mvnw`, `mvnw.cmd`, `.mvn/wrapper/maven-wrapper.properties`
    (distributionUrl → apache-maven-3.9.16);
  - в `<modules>` ровно: process-gateway, process-ui, process-model, process-engine.
- Ожидаемые тесты: отсутствуют (модулей ещё нет).
- AC: AC-03 (частично), NFR-03, NFR-05.

## T-03: Модуль process-model

- Зависимости: T-02
- Действия: `process-model/pom.xml` (parent — process-parent, packaging jar,
  зависимость только `spring-boot-starter-test` test-scope); пакеты
  `net.tyt.process.model` (+ `domain/` с `package-info.java`); `ModuleInfo.java`
  (NAME = "process-model") — design.md §5, §8.
- Критерии готовности: `./mvnw -B -pl process-model verify` → BUILD SUCCESS.
- Ожидаемые тесты: `ModuleInfoTest` (unit, surefire) — design.md §19.1.
- AC: AC-05 (process-model), FR-02, FR-04.

## T-04: Модуль process-ui

- Зависимости: T-02
- Действия: `process-ui/pom.xml` (как T-03, без compile-зависимостей); пакет
  `net.tyt.process.ui` с `ModuleInfo.java` (NAME = "process-ui");
  `src/main/resources/static/index.html` (design.md §11.2, обязан содержать
  строку `process-ui`).
- Критерии готовности: `./mvnw -B -pl process-ui verify` → BUILD SUCCESS.
- Ожидаемые тесты: `ModuleInfoTest` (NAME + наличие `static/index.html` в classpath).
- AC: AC-05 (process-ui), FR-02, FR-04.

## T-05: Модуль process-engine

- Зависимости: T-02
- Действия: `process-engine/pom.xml` (как T-03); пакеты
  `net.tyt.process.engine` (+ `service/` с `package-info.java`);
  `ModuleInfo.java` (NAME = "process-engine").
- Критерии готовности: `./mvnw -B -pl process-engine verify` → BUILD SUCCESS.
- Ожидаемые тесты: `ModuleInfoTest` (unit, surefire).
- AC: AC-05 (process-engine), FR-02, FR-04.

## T-06: Модуль process-gateway (Boot-приложение, WebFlux + Spring Cloud Gateway)

- Зависимости: T-02, T-04 (нужен process-ui)
- **Примечание (DEC-010, ADR-006):** gateway — реактивный стек. Если по
  старой версии дизайна уже созданы gateway-файлы с
  `spring-boot-starter-webmvc` — они **заменяются** по новому design.md
  §8/§11.1 (starter-webmvc не использовать).
- Действия: `process-gateway/pom.xml` (design.md §8: compile-зависимости
  process-ui, spring-cloud-starter-gateway-server-webflux
  (версия из BOM, без явного указания), spring-boot-starter-actuator;
  test — spring-boot-starter-test; spring-boot-maven-plugin с repackage);
  `GatewayApplication.java` (§11.1); пакеты `config/`, `web/` с
  `package-info.java` (§5); `src/main/resources/application.yml` (§11.1:
  порт 8080, `spring.cloud.gateway.routes: []`, actuator health+info,
  без секретов).
- Критерии готовности: `./mvnw -B -pl process-gateway verify` → BUILD SUCCESS;
  исполняемый jar собирается (`target/process-gateway-0.0.1-SNAPSHOT.jar`).
- Ожидаемые тесты: `GatewayApplicationTests` — `@SpringBootTest` `contextLoads()` (§19.1).
- AC: AC-04 (зависимость только ui), FR-05, AC-05 (process-gateway).

## T-07: Полная проверка сборки и маппинг на AC

- Зависимости: T-03, T-04, T-05, T-06
- Действия (из корня):
  - `./mvnw -B -DskipTests package` → BUILD SUCCESS, собраны все 4 модуля;
  - `./mvnw -B verify` → BUILD SUCCESS (unit-тесты; failsafe — без *IT, «No tests to run» допустимо);
  - `./mvnw -B -DskipTests validate` → BUILD SUCCESS;
  - `./mvnw -B dependency:tree` (в каждом модуле или с `-pl`) — проверить схему
    из design.md §3: в ui/model/engine поддерево `net.tyt.process` пусто;
    в gateway — ровно `net.tyt.process:process-ui`.
- Критерии готовности: все четыре команды зелёные; результаты (команда +
  фрагмент вывода) зафиксированы в `self-check.md` с явным маппингом
  AC-01..AC-05.
- Ожидаемые тесты: повторный запуск уже написанных unit-тестов.
- AC: AC-01, AC-02, AC-03, AC-04 (+ подтверждение AC-05 на review).

## Запреты на раунд

- Не создавать `*IT.java` и `src/test/resources/it/**` (зона тестировщика).
- Не вводить межмодульные зависимости, кроме gateway → ui (DEC-005).
- Не менять `artifacts/00-intake/**`, `artifacts/01-architecture/**`.
