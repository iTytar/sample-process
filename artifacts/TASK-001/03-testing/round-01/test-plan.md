# Test plan: TASK-001, 03-testing, round-01

- Роль: tester
- Дата: 2026-11-29
- Входы: `00-intake/requirements.md` (AC-01..AC-05, NFR), `01-architecture/design.md`
  (рев. 1, DEC-010; §3, §5, §6, §13, §19.2), `01-architecture/review.md` (APPROVED,
  замечания: T-06 через `-am`, JDK 25.0.3 при `--release 21`),
  `02-development/round-01/{changes,self-check}.md`
- Стек: Java 21 (`--release 21`; JDK среды 25.0.3), Spring Boot 4.2.0,
  Spring Cloud 2026.0.0 (gateway 5.1.0), Maven 3.9.16 (wrapper).
  Реактивный стек WebFlux/Netty — **MockMvc недоступен**, интеграционные
  проверки — `WebTestClient` (design.md §19.2, ADR-006).

## Интеграционные тесты (failsafe, зона тестировщика)

Новый файл: `process-gateway/src/test/java/net/tyt/process/gateway/GatewayWebIT.java`
(JUnit 5, `@SpringBootTest(webEnvironment = RANDOM_PORT)`,
`@AutoConfigureWebTestClient`, `WebTestClient`). Ресурсы IT — каталог
`process-gateway/src/test/resources/it/` (создан; в раунде данных не требует).

| № | Тест | Метод | Проверка |
|---|---|---|---|
| IT-1 | `GatewayWebIT#rootServesUiIndex` | `GET /` | `200`; `Content-Type` начинается с `text/html`; тело содержит строку `process-ui` (ADR-004: index.html из process-ui отдаёт gateway через classpath) |
| IT-2 | `GatewayWebIT#actuatorHealthIsUp` | `GET /actuator/health` | `200`; JSON, `$.status == "UP"` (design.md §13: экспонируются только health/info) |

Ограничение экспозиции actuator'а (`/actuator/env` и другие — недоступны) в
скелете не проверяется отдельным тестом: дизайн §15 не требует, а
`application.yml` дословно сверен review'ом (health,info).

## Матрица AC → проверка

| AC | Тип проверки | Команда / действие | Что проверяем |
|---|---|---|---|
| AC-01 | build (smoke) | `./mvnw -B -DskipTests package` из корня | `BUILD SUCCESS`; reactor-сводка — 4 модуля (gateway, ui, model, engine) + parent; jar gateway репакейтится (`spring-boot:repackage`) |
| AC-02 | unit + integration | `./mvnw -B verify` из корня | `BUILD SUCCESS`; unit (surefire): `GatewayApplicationTests` + `ModuleInfoTest` ×3; integration (failsafe): `GatewayWebIT` (IT-1, IT-2) — 0 failures/errors; unit и IT не смешаны (surefire excludes `**/*IT.java`) |
| AC-03 | visual + build | визуальное чтение корневого `pom.xml` + `./mvnw -B -DskipTests validate` | `<modules>` = ровно process-gateway, process-ui, process-model, process-engine; `validate` → `BUILD SUCCESS` |
| AC-04 | build (анализ зависимостей) | `./mvnw -B dependency:tree` из корня | в `process-ui`, `process-model`, `process-engine` поддерево `net.tyt.process` пусто; в `process-gateway` — ровно одна прямая ветка `net.tyt.process:process-ui` (+ её транзитивы) и больше нет (design.md §3, ADR-002, DEC-005); gateway-ветка Cloud/webflux — по §8 (5.1.0 из BOM, webflux 4.2.0) |
| AC-05 | visual (сверка с дизайн-дерево) | `find`-перечисление `*.java` и `src/main/resources` всех модулей + сверка с design.md §5/§6 | gateway: `GatewayApplication.java` + `config/`, `web/` (package-info); ui: `ModuleInfo.java` + `static/index.html` (строка `process-ui`); model: `ModuleInfo.java` + `domain/`; engine: `ModuleInfo.java` + `service/`; `src/main/resources` во всех 4 модулях; всего 12 java-файлов по §6 |

## NFR (сопутствующая проверка)

| NFR | Проверка |
|---|---|
| NFR-01 | = AC-01 |
| NFR-02 | = AC-02 |
| NFR-03 | окружение: `java.version=21` в корневом pom, wrapper → Maven 3.9.16 (`./mvnw -version`), Boot 4.2.0 (starter-parent), сборка проходит |
| NFR-04 | визуальный: `application.yml` (16 строк) без секретов; тесты без реальных данных (сверено review.md) |
| NFR-05 | все команды выполняются из корня через `./mvnw` |

## Замечания по среде (из review.md / self-check.md)

1. JDK среды — 25.0.3, компиляция с `--release 21` (NFR-03 соблюдён); строгий
   JDK 21 не требуется.
2. По-модульные проверки (если понадобятся) — с `-am` (эквивалент T-06;
   процесс-ui — SNAPSHOT, не установлен в локальный репозиторий).
3. В jar gateway транзитивно присутствует `tomcat-embed-el` (EL-реализация из
   starter-validation), не Tomcat-сервер — не дефект (review.md, замечание 2).

## Условия PASS

Все 5 AC подтверждены; `GatewayWebIT` зелёный в `./mvnw -B verify`;
открытых дефектов blocker/major нет.
