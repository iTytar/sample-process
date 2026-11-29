# Changes: TASK-001, 02-development, round-01

- Роль: developer
- Дата: 2026-11-29
- Охват: T-01..T-07 (раунд завершён). Gateway — по пересмотренному дизайну
  (design.md рев. 1, DEC-010, ADR-006).

## T-01: git init и проверка identity (DEC-008)

| Действие | Результат |
|---|---|
| `git init -b main` в корне `/home/region.cbr.ru/69tytaria/projects/github/sample-process` | выполнено; `git branch --show-current` → `main` |
| `git config user.name` | **задан**: `Игорь Тытарь` (origin: `/home/region.cbr.ru/69tytaria/.gitconfig`, глобальный) |
| `git config user.email` | **задан**: `69TytarIA@region.cbr.ru` (origin: `/home/region.cbr.ru/69tytaria/.gitconfig`, глобальный) |

Локальные значения НЕ задавались. Коммитов я не делал — их делает
менеджер после шага (DEC-008).

## T-02: корневой pom, .gitignore, Maven Wrapper

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `pom.xml` (корень) | создан: `net.tyt.process:process-parent:0.0.1-SNAPSHOT`, packaging `pom`, parent = `org.springframework.boot:spring-boot-starter-parent:4.2.0`, ровно 4 модуля, `java.version=21`, surefire (excludes `**/*IT.java`) + failsafe (includes `**/*IT.java`, goals integration-test/verify) | FR-01, AC-03, NFR-03; design.md §7, ADR-005 | T-02 |
| `pom.xml` (корень) | **изменён по DEC-010**: добавлен `dependencyManagement` с BOM `org.springframework.cloud:spring-cloud-dependencies:2026.0.0` (type `pom`, scope `import`) | единая точка версий Cloud-артефактов; design.md §7 (рев. 1) | T-06 |
| `.gitignore` | создан по design.md §10 (target/, *.log, .idea/, *.iml, .vscode/, .DS_Store); `artifacts/`, `.opencode/` НЕ исключены | artifact-contract: в .gitignore только сборочный мусор | T-02 |
| `mvnw`, `mvnw.cmd`, `.mvn/wrapper/maven-wrapper.properties` | создан Maven Wrapper: `distributionUrl` → `apache-maven-3.9.16-bin.zip`, `distributionType=only-script`, `wrapperVersion=3.3.4` | NFR-03, NFR-05; design.md §9 | T-02 |

**Способ генерации wrapper (зафиксировано):** локальный `mvn` в окружении
разработчика — 3.8.8. Wrapper сгенерирован из корня с явной GAV-привязкой
плагина (design.md §9):

```bash
mvn -B -N org.apache.maven.plugins:maven-wrapper-plugin:3.3.4:wrapper -Dmaven=3.9.16 -Dtype=only-script
```

(3.3.4 — актуальный 3.3.x по maven-metadata.xml Maven Central, 2026-11-29;
запасной путь §9 не понадобился.) Выверка: `./mvnw -version` →
`Apache Maven 3.9.16`; `./mvnw -B -N validate` → BUILD SUCCESS.

## T-03: модуль process-model

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `process-model/pom.xml` | создан: parent `process-parent`, packaging `jar`, единственная зависимость `spring-boot-starter-test` (test) | FR-02, FR-03 (compile-зависимостей нет), ADR-002; design.md §8 | T-03 |
| `process-model/src/main/java/net/tyt/process/model/ModuleInfo.java` | создан: `NAME = "process-model"` | design.md §5 | T-03 |
| `process-model/src/main/java/net/tyt/process/model/domain/package-info.java` | создан: плейсхолдер пакета `domain` | FR-04; design.md §5 | T-03 |
| `process-model/src/main/resources/.gitkeep` | создан (пустой): фиксирует каталог ресурсов | FR-02, design.md §6 | T-03 |
| `process-model/src/test/java/net/tyt/process/model/ModuleInfoTest.java` | создан: JUnit 5 + AssertJ, `NAME == "process-model"` | design.md §19.1 | T-03 |

## T-04: модуль process-ui

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `process-ui/pom.xml` | создан: как T-03 (только starter-test, test-scope) | FR-02, FR-03, ADR-002; design.md §8 | T-04 |
| `process-ui/src/main/java/net/tyt/process/ui/ModuleInfo.java` | создан: `NAME = "process-ui"` | design.md §5 | T-04 |
| `process-ui/src/main/resources/static/index.html` | создан: плейсхолдер-страница, содержит строку `process-ui` (анкер для IT тестировщика) | design.md §11.2, ADR-004 | T-04 |
| `process-ui/src/test/java/net/tyt/process/ui/ModuleInfoTest.java` | создан: 2 теста — `NAME == "process-ui"`; `static/index.html` на classpath | design.md §19.1 | T-04 |

## T-05: модуль process-engine

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `process-engine/pom.xml` | создан: как T-03 | FR-02, FR-03, ADR-002; design.md §8 | T-05 |
| `process-engine/src/main/java/net/tyt/process/engine/ModuleInfo.java` | создан: `NAME = "process-engine"` | design.md §5 | T-05 |
| `process-engine/src/main/java/net/tyt/process/engine/service/package-info.java` | создан: плейсхолдер пакета `service` | FR-04; design.md §5 | T-05 |
| `process-engine/src/main/resources/.gitkeep` | создан (пустой) | FR-02, design.md §6 | T-05 |
| `process-engine/src/test/java/net/tyt/process/engine/ModuleInfoTest.java` | создан: JUnit 5 + AssertJ, `NAME == "process-engine"` | design.md §19.1 | T-05 |

## T-06: модуль process-gateway (WebFlux + Spring Cloud Gateway, DEC-010/ADR-006)

### Хронология

1. До DEC-010 gateway был создан по первоначальному дизайну
   (starter-webmvc): `process-gateway/pom.xml`, `GatewayApplication.java`,
   `config/package-info.java`, `web/package-info.java`, `application.yml`,
   `GatewayApplicationTests.java`.
2. DEC-010: файлы по инструкции менеджера сохранены без правок до
   пересмотра дизайна.
3. После пересмотра (design.md рев. 1) webmvc-файлы **заменены** по
   §7/§8/§11.1; `GatewayApplication.java` и `GatewayApplicationTests.java`
   по новому дизайну совпали с созданными дословно — содержимое не менялось
   (проверено сверкой с §11.1/§19.1).

### Финальный состав изменений

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `pom.xml` (корень) | `dependencyManagement` + BOM `spring-cloud-dependencies:2026.0.0` (import) | design.md §7 (рев. 1); единая точка Cloud-версий | T-06 |
| `process-gateway/pom.xml` | **заменена** зависимость `spring-boot-starter-webmvc` на `org.springframework.cloud:spring-cloud-starter-gateway-server-webflux` (версия **не указана** — из BOM 2026.0.0, резолвится 5.1.0); сохранены: process-ui (compile), spring-boot-starter-actuator, spring-boot-starter-test (test), spring-boot-maven-plugin (repackage) | design.md §8 (рев. 1), ADR-006: Cloud Gateway несовместим с MVC | T-06 |
| `process-gateway/src/main/resources/application.yml` | добавлен блок `spring.cloud.gateway.routes: []` (placeholder: в скелете маршрутов нет); сохранены name, порт 8080, actuator health+info | design.md §11.1 (рев. 1) | T-06 |
| `process-gateway/src/main/java/net/tyt/process/gateway/GatewayApplication.java` | создан (до DEC-010), по новому дизайну **без изменений** (совпадает с §11.1) | FR-05; design.md §11.1 | T-06 |
| `process-gateway/src/main/java/net/tyt/process/gateway/config/package-info.java` | создан (до DEC-010), без изменений — структура §5 рев. 1 не изменилась | FR-04; design.md §5 | T-06 |
| `process-gateway/src/main/java/net/tyt/process/gateway/web/package-info.java` | создан (до DEC-010), без изменений — структура §5 рев. 1 не изменилась | FR-04; design.md §5 | T-06 |
| `process-gateway/src/test/java/net/tyt/process/gateway/GatewayApplicationTests.java` | создан (до DEC-010), по новому дизайну **без изменений** (`@SpringBootTest` `contextLoads()`, реактивное mock-окружение) | design.md §19.1 (рев. 1) | T-06 |

### Выверка стека (после замены)

- `dependency:tree`: ровно одна ветка `net.tyt.process:process-ui:compile`;
  `spring-cloud-starter-gateway-server-webflux:5.1.0:compile` →
  транзитивно `spring-boot-starter-webflux:4.2.0` (reactor-netty 1.4.0,
  netty 4.2.20) — подтверждено, версия Cloud без явного указания (из BOM).
- Исполняемый jar `process-gateway/target/process-gateway-0.0.1-SNAPSHOT.jar`
  собран с `spring-boot:4.2.0:repackage`; в `BOOT-INF/lib` — reactor-netty/netty
  и spring-cloud-gateway 5.1.0; `tomcat-embed-core`/`tomcat-embed-websocket`
  **отсутствуют** (встроенный сервер — Netty). `tomcat-embed-el` присутствует
  транзитивно (`spring-boot-starter-validation` ← starter-gateway-server-webflux)
  — это EL-реализация, не сервер.

## Замечания по окружению

- Локальный JDK: **25.0.3**; компиляция с `--release 21` (java.version=21,
  NFR-03) — целевой уровень Java 21 соблюдён.
- `artifacts/TASK-001/02-development/round-01/**` записан средствами shell:
  зона edit разработчика — `artifacts/02-development/**` (без `TASK-*`);
  дефект конфигурации — Q-DEV-01, решение принято (DEC-011, исполнение
  пользователем), не блокирует.
