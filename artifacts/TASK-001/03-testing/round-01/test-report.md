# Test report: TASK-001, 03-testing, round-01

- Роль: tester
- Дата: 2026-11-29
- Вердикт: **PASS**
- Входы: `00-intake/requirements.md` (AC-01..AC-05, NFR-01..NFR-05),
  `01-architecture/design.md` (рев. 1, DEC-010), `01-architecture/review.md`
  (APPROVED), `02-development/round-01/{changes,self-check}.md`

## Окружение

| Параметр | Значение |
|---|---|
| ОС | Linux |
| JDK | 25.0.3 (Oracle) — компиляция с `--release 21` (`java.version=21`, NFR-03; замечание review.md учтено, не нарушение) |
| Maven | 3.9.16 (Maven Wrapper, `./mvnw`; `distributionUrl` → apache-maven-3.9.16) |
| Spring Boot | 4.2.0 (spring-boot-starter-parent) |
| Spring Cloud | 2026.0.0 (BOM), `spring-cloud-starter-gateway-server-webflux:5.1.0` |
| surefire / failsafe | 3.6.1 (конфигурация в корневом `pom.xml`: surefire excludes `**/*IT.java`, failsafe includes `**/*IT.java`, goals integration-test/verify) — проверено дословно, вопрос по failsafe не требуется |
| Стек gateway | реактивный: WebFlux + Netty (`Netty started on port 39291 (http)` в логе IT); MockMvc недоступен — WebTestClient (design.md §19.2) |

## Созданные файлы (зона тестировщика)

- `process-gateway/src/test/java/net/tyt/process/gateway/GatewayWebIT.java` — интеграционный тест (JUnit 5, `@SpringBootTest(webEnvironment = RANDOM_PORT)`, `WebTestClient`):
  - IT-1 `rootServesUiIndex`: `GET /` → 200, `Content-Type` начинается с `text/html`, тело содержит `process-ui` (ADR-004);
  - IT-2 `actuatorHealthIsUp`: `GET /actuator/health` → 200, JSON `$.status == "UP"` (design.md §13).
- `process-gateway/src/test/resources/it/` — каталог ресурсов IT (создан по design.md §6, фиксация `.gitkeep`; данных в раунде не требуется).
- `artifacts/TASK-001/03-testing/round-01/{test-plan,test-report,defects,questions-to-manager}.md`, `step.json`.

**Отклонение механизма (не дефект, предусмотрено design.md §19.2):** в Spring
Boot 4.2.0 аннотация `@AutoConfigureWebTestClient`
(`org.springframework.boot.test.autoconfigure.web.reactive`) **удалена** —
проверено по `spring-boot-test-autoconfigure-4.2.0.jar` (пакета
`web.reactive` в артефакте нет; поиск по всем test-модулям Boot 4.2.0 —
отсутствует). Использован эквивалентный механизм, прямо допустимый
§19.2: ручная привязка `WebTestClient.bindToServer().baseUrl("http://localhost:"
+ @LocalServerPort)`; `LocalServerPort` в Boot 4.2.0 сохранён
(`org.springframework.boot.test.web.server.LocalServerPort`),
`WebTestClient` — из `spring-test:7.0.11` (в `spring-boot-starter-test`).
Контракт §13 (пути, коды, подстроки, JSON status) — без изменений.

## Команды и результаты (все — из корня, NFR-05)

### 1. AC-01: `./mvnw -B -DskipTests package`

```text
[INFO] --- spring-boot:4.2.0:repackage (repackage) @ process-gateway ---
[INFO] Replacing main artifact .../process-gateway-0.0.1-SNAPSHOT.jar with repackaged archive, adding nested dependencies in BOOT-INF/.
[INFO] Reactor Summary for process-parent 0.0.1-SNAPSHOT:
[INFO] process-parent ..................................... SUCCESS [  0.024 s]
[INFO] process-ui ......................................... SUCCESS [  0.485 s]
[INFO] process-gateway .................................... SUCCESS [ 33.651 s]
[INFO] process-model ...................................... SUCCESS [  0.035 s]
[INFO] process-engine ..................................... SUCCESS [  0.021 s]
[INFO] BUILD SUCCESS
```

Результат: `BUILD SUCCESS`, собраны все 4 модуля + parent, jar gateway
репакейтится. **AC-01 ✅**

### 2. AC-02: `./mvnw -B verify`

```text
[INFO] --- surefire:3.6.1:test (default-test) @ process-ui ---
[INFO] Running net.tyt.process.ui.ModuleInfoTest
[INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0
[INFO] --- surefire:3.6.1:test (default-test) @ process-gateway ---
[INFO] Running net.tyt.process.gateway.GatewayApplicationTests
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 1.994 s
[INFO] --- failsafe:3.6.1:integration-test (default) @ process-gateway ---
[INFO] Running net.tyt.process.gateway.GatewayWebIT
[INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 2.294 s
[INFO] --- surefire:3.6.1:test (default-test) @ process-model ---
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0
[INFO] --- surefire:3.6.1:test (default-test) @ process-engine ---
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0
[INFO] Reactor Summary for process-parent 0.0.1-SNAPSHOT:
[INFO] process-parent ..................................... SUCCESS [  0.155 s]
[INFO] process-ui ......................................... SUCCESS [  2.901 s]
[INFO] process-gateway .................................... SUCCESS [ 18.767 s]
[INFO] process-model ...................................... SUCCESS [  2.443 s]
[INFO] process-engine ..................................... SUCCESS [  2.473 s]
[INFO] BUILD SUCCESS
```

Результат: `BUILD SUCCESS`; unit (surefire) — 5 тестов (2+1+1+1), integration
(failsafe) — `GatewayWebIT` 2 теста; 0 failures/errors/skipped. Разделение
unit/IT соблюдено (IT не прогоняет surefire, unit не попадает в failsafe).
Логи IT подтверждают реактивный сервер: `Netty started on port 39291 (http)`.
**AC-02 ✅**

### 3. AC-03: визуальная проверка + `./mvnw -B -DskipTests validate`

Корневой `pom.xml` (прочитан дословно): `<modules>` = ровно
`process-gateway`, `process-ui`, `process-model`, `process-engine`;
parent = `org.springframework.boot:spring-boot-starter-parent:4.2.0`;
`java.version=21`; BOM `spring-cloud-dependencies:2026.0.0` (import);
surefire+failsafe на месте.

```text
$ ./mvnw -B -DskipTests validate
[INFO] process-parent ..................................... SUCCESS
[INFO] process-ui ......................................... SUCCESS
[INFO] process-gateway .................................... SUCCESS
[INFO] process-model ...................................... SUCCESS
[INFO] process-engine ..................................... SUCCESS
[INFO] BUILD SUCCESS
```

**AC-03 ✅**

### 4. AC-04: `./mvnw -B dependency:tree`

`BUILD SUCCESS`. Строки `net.tyt.process` в дереве всех модулей:
собственные корневые строки артефактов (parent/ui/model/engine) и ровно одна
межмодульная зависимость:

```text
--- dependency:3.11.0:tree (default-cli) @ process-gateway ---
net.tyt.process:process-gateway:jar:0.0.1-SNAPSHOT
+- net.tyt.process:process-ui:jar:0.0.1-SNAPSHOT:compile     ← ЕДИНСТВЕННАЯ ветка net.tyt.process
+- org.springframework.cloud:spring-cloud-starter-gateway-server-webflux:jar:5.1.0:compile
|  +- org.springframework.cloud:spring-cloud-starter:jar:5.1.0:compile
|  +- org.springframework.cloud:spring-cloud-gateway-server-webflux:jar:5.1.0:compile
|  |  +- org.springframework.boot:spring-boot-starter-validation:jar:4.2.0:compile
|  |  |  \- org.springframework.boot:spring-boot-validation:jar:4.2.0:compile
|  |  |     +- org.apache.tomcat.embed:tomcat-embed-el:jar:11.0.27:compile   (EL-реализация, не сервер — см. review.md)
|  |  \- org.springframework.boot:spring-boot-restclient:jar:4.2.0:compile
|  \- org.springframework.boot:spring-boot-starter-webflux:jar:4.2.0:compile
|     +- org.springframework.boot:spring-boot-starter-jackson:jar:4.2.0:compile
|     \- org.springframework.boot:spring-boot-starter-reactor-netty:jar:4.2.0:compile
|        \- io.projectreactor.netty:reactor-netty-http:jar:1.4.0:compile (+ netty 4.2.20.Final)
...
```

В `process-ui`, `process-model`, `process-engine` поддерево `net.tyt.process`
**пусто** (только `spring-boot-starter-test:4.2.0:test` и транзитивы).
В `process-gateway` — ровно `process-ui:compile` + Cloud 5.1.0 (версия из
BOM, явной нет) и webflux 4.2.0 (транзитив) — по design.md §3/§8.
**AC-04 ✅**

### 5. AC-05: сверка пакетной структуры с design.md §5/§6

Полный `find`-перечень файлов (сверен с деревом §6 дословно):

```text
process-gateway/src/main/java/net/tyt/process/gateway/
├── GatewayApplication.java
├── config/package-info.java
└── web/package-info.java
process-gateway/src/main/resources/application.yml
process-gateway/src/test/java/net/tyt/process/gateway/GatewayApplicationTests.java
process-gateway/src/test/java/net/tyt/process/gateway/GatewayWebIT.java      (новая зона тестировщика)
process-gateway/src/test/resources/it/.gitkeep                              (новая зона тестировщика)
process-ui/src/main/java/net/tyt/process/ui/ModuleInfo.java
process-ui/src/main/resources/static/index.html   (содержит строку «process-ui» — проверено cat)
process-ui/src/test/java/net/tyt/process/ui/ModuleInfoTest.java
process-model/src/main/java/net/tyt/process/model/ModuleInfo.java
process-model/src/main/java/net/tyt/process/model/domain/package-info.java
process-model/src/main/resources/.gitkeep
process-model/src/test/java/net/tyt/process/model/ModuleInfoTest.java
process-engine/src/main/java/net/tyt/process/engine/ModuleInfo.java
process-engine/src/main/java/net/tyt/process/engine/service/package-info.java
process-engine/src/main/resources/.gitkeep
process-engine/src/test/java/net/tyt/process/engine/ModuleInfoTest.java
```

12 java-файлов main+test (без IT) — ровно по §6; базовые пакеты
`net.tyt.process.<module>` (DEC-003); `src/main/resources` во всех 4 модулях
(FR-02); gateway `application.yml` дословно по §11.1 (routes `[]`, порт 8080,
actuator health+info) — проверено при AC-03. **AC-05 ✅**

## Матрица покрытия AC

| AC | Проверка | Результат |
|---|---|---|
| AC-01 | `./mvnw -B -DskipTests package` → BUILD SUCCESS, 4 модуля | ✅ |
| AC-02 | `./mvnw -B verify` → BUILD SUCCESS; unit 5/5 + IT 2/2 (failsafe) | ✅ |
| AC-03 | `<modules>` = ровно 4 (визуально) + `./mvnw -B -DskipTests validate` → BUILD SUCCESS | ✅ |
| AC-04 | `./mvnw -B dependency:tree`: поддерево net.tyt.process пусто в ui/model/engine; в gateway — ровно process-ui + транзитивы | ✅ |
| AC-05 | `find`-сверка структуры с design.md §5/§6 (12 java-файлов, resources, строка «process-ui» в index.html) | ✅ |

Покрытие: **5/5**. API-контракт §13 подтверждён интеграционно (IT-1, IT-2).

## Дефекты

Не обнаружено (`defects.md`).

## Открытые вопросы

Нет (`questions-to-manager.md`). Отклонение по `@AutoConfigureWebTestClient`
не вопрос: design.md §19.2 прямо допускает эквивалентный механизм при
сохранении контракта §13.

## Вердикт

**PASS** — все 5 AC подтверждены, открытых дефектов blocker/major нет
(дефектов нет вообще), тесты не отключались, `@Disabled` не использовалось.
