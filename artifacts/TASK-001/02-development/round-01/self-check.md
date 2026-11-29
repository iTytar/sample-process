# Self-check: TASK-001, 02-development, round-01

- Роль: developer
- Дата: 2026-11-29
- Охват: T-01..T-07 завершены; gateway — по пересмотренному дизайну
  (design.md рев. 1, DEC-010, ADR-006).
- Среда: JDK 25.0.3 (компиляция с `--release 21`), Apache Maven 3.9.16
  (через Maven Wrapper, команды — только `./mvnw`), Spring Boot 4.2.0,
  Spring Cloud 2026.0.0 (gateway 5.1.0).

## Команды и результаты (все — из корня проекта, NFR-05)

### 1. T-01: git

```bash
$ git init -b main
Инициализирован пустой репозиторий Git в /home/region.cbr.ru/69tytaria/projects/github/sample-process/.git/
$ git branch --show-current
main
$ git config user.name
Игорь Тытарь
$ git config user.email
69TytarIA@region.cbr.ru
$ git config --show-origin user.name
file:/home/region.cbr.ru/69tytaria/.gitconfig Игорь Тытарь
$ git config --show-origin user.email
file:/home/region.cbr.ru/69tytaria/.gitconfig 69TytarIA@region.cbr.ru
```

Критерии T-01: ветка `main` ✅; identity задан глобально ✅; коммиты — менеджеру.

### 2. T-02: wrapper и корневой pom

```bash
$ mvn -B -N org.apache.maven.plugins:maven-wrapper-plugin:3.3.4:wrapper -Dmaven=3.9.16 -Dtype=only-script
[INFO] Configuring .mvn/wrapper/maven-wrapper.properties to use Maven 3.9.16 and download from https://repo.maven.apache.org/maven2
[INFO] BUILD SUCCESS
$ cat .mvn/wrapper/maven-wrapper.properties
wrapperVersion=3.3.4
distributionType=only-script
distributionUrl=https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/3.9.16/apache-maven-3.9.16-bin.zip
$ ./mvnw -version
Apache Maven 3.9.16 (2bdd9fddda4b155ebf8000e807eb73fd829a51d5)
$ ./mvnw -B -N validate
[INFO] BUILD SUCCESS
```

Критерии T-02: `validate` ✅; `mvnw`, `mvnw.cmd`, `.mvn/wrapper/` ✅;
`<modules>` ровно 4 (process-gateway, process-ui, process-model, process-engine) ✅.

### 3. T-03/T-04/T-05: по-модульные verify

```bash
$ ./mvnw -B -pl process-model verify
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.048 s -- in net.tyt.process.model.ModuleInfoTest
[INFO] BUILD SUCCESS

$ ./mvnw -B -pl process-ui verify
[INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.054 s -- in net.tyt.process.ui.ModuleInfoTest
[INFO] BUILD SUCCESS

$ ./mvnw -B -pl process-engine verify
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.048 s -- in net.tyt.process.engine.ModuleInfoTest
[INFO] BUILD SUCCESS
```

Критерии готовности T-03/T-04/T-05 ✅ (failsafe: «No tests to run» — в
скелете нет `*IT`, зона тестировщика).

### 4. T-06: gateway (WebFlux + Spring Cloud Gateway)

```bash
$ ./mvnw -B -pl process-gateway -am verify
[INFO] Building process-ui 0.0.1-SNAPSHOT                                 [2/3]
[INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0
[INFO] Building process-gateway 0.0.1-SNAPSHOT                            [3/3]
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 2.264 s -- in net.tyt.process.gateway.GatewayApplicationTests
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0
[INFO] Building jar: .../process-gateway/target/process-gateway-0.0.1-SNAPSHOT.jar
[INFO] --- spring-boot:4.2.0:repackage (repackage) @ process-gateway ---
[INFO] Replacing main artifact .../process-gateway-0.0.1-SNAPSHOT.jar with repackaged archive, adding nested dependencies in BOOT-INF/.
[INFO] BUILD SUCCESS
```

Примечание к критерию: в tasks.md критерий записан как
`./mvnw -B -pl process-gateway verify`; без `-am` процесс-ui (SNAPSHOT,
не установленный в локальный репозиторий) резолвиться не может, поэтому
исполнен канонический эквивалент с `-am` (сборка нужных модулей реактора).
Дополнительно: `contextLoads()` прошёл на реактивном стеке (WebFlux);
в jar — reactor-netty/netty 4.2.20 + spring-cloud-gateway 5.1.0,
`tomcat-embed-core`/`tomcat-embed-websocket` отсутствуют (сервер — Netty).

### 5. T-07: четыре проверки из корня

```bash
$ ./mvnw -B -DskipTests package
[INFO] Reactor Summary for process-parent 0.0.1-SNAPSHOT:
[INFO] process-parent ..................................... SUCCESS [  0.024 s]
[INFO] process-ui ......................................... SUCCESS [  0.510 s]
[INFO] process-gateway .................................... SUCCESS [  2.604 s]
[INFO] process-model ...................................... SUCCESS [  0.020 s]
[INFO] process-engine ..................................... SUCCESS [  0.021 s]
[INFO] BUILD SUCCESS

$ ./mvnw -B verify
[INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0   (process-ui)
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0   (process-gateway, GatewayApplicationTests)
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0   (process-model)
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0   (process-engine)
[INFO] Reactor Summary for process-parent 0.0.1-SNAPSHOT:
[INFO] process-parent ..................................... SUCCESS [  0.168 s]
[INFO] process-ui ......................................... SUCCESS [  3.005 s]
[INFO] process-gateway .................................... SUCCESS [  9.731 s]
[INFO] process-model ...................................... SUCCESS [  2.514 s]
[INFO] process-engine ..................................... SUCCESS [  2.509 s]
[INFO] BUILD SUCCESS

$ ./mvnw -B -DskipTests validate
[INFO] BUILD SUCCESS
(all 5 reactor modules: SUCCESS)

$ ./mvnw -B dependency:tree
[INFO] BUILD SUCCESS
```

Фрагменты dependency:tree (проверка схемы §3 / AC-04):

```text
--- dependency:3.11.0:tree (default-cli) @ process-ui ---
net.tyt.process:process-ui:jar:0.0.1-SNAPSHOT
\- org.springframework.boot:spring-boot-starter-test:jar:4.2.0:test
   (дальше — транзитивы starter-test; ни одной ветки net.tyt.process)

--- dependency:3.11.0:tree (default-cli) @ process-model ---
net.tyt.process:process-model:jar:0.0.1-SNAPSHOT
\- org.springframework.boot:spring-boot-starter-test:jar:4.2.0:test
   (аналогично: межмодульных зависимостей нет)

--- dependency:3.11.0:tree (default-cli) @ process-engine ---
net.tyt.process:process-engine:jar:0.0.1-SNAPSHOT
\- org.springframework.boot:spring-boot-starter-test:jar:4.2.0:test
   (аналогично: межмодульных зависимостей нет)

--- dependency:3.11.0:tree (default-cli) @ process-gateway ---
net.tyt.process:process-gateway:jar:0.0.1-SNAPSHOT
+- net.tyt.process:process-ui:jar:0.0.1-SNAPSHOT:compile        ← ЕДИНСТВЕННАЯ ветка net.tyt.process
+- org.springframework.cloud:spring-cloud-starter-gateway-server-webflux:jar:5.1.0:compile
|  +- org.springframework.cloud:spring-cloud-starter:jar:5.1.0:compile
|  +- org.springframework.cloud:spring-cloud-gateway-server-webflux:jar:5.1.0:compile
|  \- org.springframework.boot:spring-boot-starter-webflux:jar:4.2.0:compile
|     +- org.springframework.boot:spring-boot-starter-reactor-netty:jar:4.2.0:compile
|     |  \- io.projectreactor.netty:reactor-netty-http:jar:1.4.0:compile (+ netty 4.2.20.Final)
|     +- org.springframework.boot:spring-boot-reactor:jar:4.2.0:compile
|     \- org.springframework.boot:spring-boot-webflux:jar:4.2.0:compile
|        \- org.springframework.boot:spring-boot-web-server:jar:4.2.0:compile
+- org.springframework.boot:spring-boot-starter-actuator:jar:4.2.0:compile
\- org.springframework.boot:spring-boot-starter-test:jar:4.2.0:test
```

(Версия `spring-cloud-starter-gateway-server-webflux:5.1.0` взята из BOM
`spring-cloud-dependencies:2026.0.0` — в модульном pom явной версии нет.)

## Маппинг на AC

| AC | Статус | Доказательство |
|---|---|---|
| AC-01 | ✅ | п. 5: `./mvnw -B -DskipTests package` → BUILD SUCCESS; reactor-сводка: 4 модуля (ui, gateway, model, engine) + parent — все SUCCESS. |
| AC-02 | ✅ | п. 5: `./mvnw -B verify` → BUILD SUCCESS; 5 unit-тестов (2+1+1+1) — 0 failures/errors; failsafe без `*IT` — «No tests to run», что допустимо по T-07. |
| AC-03 | ✅ | `<modules>` в корневом `pom.xml` = ровно process-gateway, process-ui, process-model, process-engine; `./mvnw -B -DskipTests validate` → BUILD SUCCESS (п. 5); визуальная проверка — changes.md. |
| AC-04 | ✅ | п. 5: `dependency:tree` — в process-ui/process-model/process-engine поддерево `net.tyt.process` **пусто** (только starter-test, test-scope); в process-gateway **ровно одна** ветка `net.tyt.process:process-ui:compile` + транзитивы Spring (Cloud 5.1.0, webflux/actuator 4.2.0) — схема §3/ADR-002 соблюдена. Финальное подтверждение — review архитектора. |
| AC-05 | ✅ (ожидает визуального подтверждения на review) | gateway: `net.tyt.process.gateway` (+`config/`, `web/`) — §5; ui: `net.tyt.process.ui` + `static/index.html` (строка `process-ui` присутствует) — §5/§11.2; model: `net.tyt.process.model` (+`domain/`) — §5; engine: `net.tyt.process.engine` (+`service/`) — §5. Файлы перечислены в changes.md. |

## Известные ограничения и риски

1. **JDK среды — 25.0.3**, NFR-03 требует Java 21: целевой уровень
   соблюдён (`--release 21` через `java.version=21`); сборка на более новом
   JDK допустима. Если нужен строгий JDK 21 — вопрос окружения (devops).
2. Критерий T-06 исполнен как `-pl process-gateway -am verify` (см. п. 4):
   без `-am` процесс-ui SNAPSHOT не резолвится из репозиториев.
3. `tomcat-embed-el` в jar gateway — транзитив `spring-boot-starter-validation`
   (EL-реализация), не встроенный Tomcat; сервер — Netty (проверено).
4. Расхождений API Boot 4.2.0 / Cloud 2026.0.0 в рамках скелета
   не выявлено; вопросы о них не оформлялись.
5. Зона edit разработчика не покрывает `artifacts/TASK-*/02-development/**`
   (конфигурационный дефект класса DEC-009): файлы раунда записаны через
   shell. Q-DEV-01 — решение принято (DEC-011, исполнение пользователем),
   не блокирует.
