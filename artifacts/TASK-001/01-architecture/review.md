# Review реализации

- TASK: TASK-001
- Раунд: 01
- Проверено: design.md (рев. 1, DEC-010), ADR-001..ADR-006, tasks.md,
  `02-development/round-01/{plan,changes,self-check}.md`, код: корневой `pom.xml`,
  pom'ы 4 модулей, `GatewayApplication.java`, `application.yml`, `ModuleInfo.java`
  ×3, `package-info.java` ×4, unit-тесты ×4, `static/index.html`, `.gitignore`,
  `.mvn/wrapper/maven-wrapper.properties`, `mvnw`/`mvnw.cmd`
- Прямая проверка: чтение всех указанных файлов; полнота файлового состава —
  перебор всех `*.java` (12 файлов — ровно по design.md §6); `git status`
  (ветка `main`, дерево чистое — коммит менеджера выполнен).
- Вердикт: **APPROVED**

## Соответствие дизайну

- [x] API-контракт — §13: других эндпоинтов, кроме статической `/`
  (index.html из process-ui — строка `process-ui` в файле подтверждена) и
  `/actuator/health` (actuator-зависимость + exposure health,info в yml),
  нет; контроллеров/DTO в скелете нет — как задумано.
- [x] Модель данных и миграции — N/A (design.md §14: БД вне scope); схем,
  миграций, БД-зависимостей в коде и pom'ах нет.
- [x] Транзакции — N/A (§14); транзакционных аннотаций/конфигураций нет.
- [x] Безопасность — §15: `application.yml` без секретов (16 строк, проверено
  дословно); actuator-экспозиция ограничена `health,info`; чувствительных
  данных в тестовой конфигурации нет.
- [x] Конфигурация — §11.1/§16: yml дословно по §11.1 (`spring.cloud.gateway.routes: []`,
  порт 8080, actuator health,info); `application-local.yml` не создан;
  переопределение — внешними переменными (SERVER_PORT).
- [x] Наблюдаемость — §17: actuator health/info настроен; логging — стандартный
  Boot; других требований к скелету нет.
- [x] Тесты соответствуют дизайну — §19.1: `GatewayApplicationTests`
  (`@SpringBootTest` `contextLoads()`), `ModuleInfoTest` ×3 (JUnit 5 + AssertJ,
  без Spring-контекста; ui — дополнительно проверка `static/index.html` в
  classpath). `*IT.java` не созданы (glob: 0 файлов), `src/test/resources/it/**`
  отсутствует — зоны соблюдены.
- [x] Схема зависимостей — §3/ADR-002/DEC-005: в `process-ui`, `process-model`,
  `process-engine` — единственная зависимость `spring-boot-starter-test` (test);
  межмодульных зависимостей нет (включая test-scope); в `process-gateway` —
  ровно `process-ui` (compile, `${project.version}`) + Cloud/Boot-зависимости.
  Фрагменты `dependency:tree` в self-check.md согласованы с содержимым pom'ов
  (независимо сверено: других `net.tyt.process`-зависимостей в pom'ах нет).
- [x] Корневой pom — §7: parent `spring-boot-starter-parent:4.2.0`,
  `net.tyt.process:process-parent:0.0.1-SNAPSHOT`, packaging `pom`, ровно 4
  модуля (AC-03), `java.version=21`, BOM `spring-cloud-dependencies:2026.0.0`
  (type pom, scope import) в `dependencyManagement`, surefire (excludes
  `**/*IT.java`) + failsafe (includes `**/*IT.java`, goals
  integration-test/verify) — все пункты дословно.
- [x] process-gateway — §8/ADR-006: `spring-cloud-starter-gateway-server-webflux`
  **без явной версии** (из BOM 2026.0.0 → 5.1.0, подтверждено dependency:tree
  в self-check); `spring-boot-starter-webmvc` отсутствует (pom прочитан
  полностью: 4 зависимости); actuator; process-ui (compile);
  `spring-boot-maven-plugin` (repackage — из pluginManagement starter-parent,
  в jar — reactor-netty/netty, tomcat-embed-core/websocket отсутствуют —
  см. self-check п. 4).
- [x] Пакетная структура — §5/§6 (AC-05): полный список `*.java` (12 файлов)
  совпадает с деревом §6: gateway `net.tyt.process.gateway` (+`config/`,
  `web/` — package-info), ui `net.tyt.process.ui` (ModuleInfo + static/),
  model `net.tyt.process.model` (+`domain/` package-info, resources/.gitkeep),
  engine `net.tyt.process.engine` (+`service/` package-info, resources/.gitkeep);
  `GatewayApplication.java` и `ModuleInfo.java` ×3 — дословно по §5/§11.1.
- [x] Wrapper/.gitignore — §9/§10: `maven-wrapper.properties` →
  apache-maven-3.9.16, only-script; `.gitignore` дословно по §10
  (artifacts/, .opencode/ не исключены).
- [x] Запреты: `*IT.java` — 0; `System.out.println`/TODO/FIXME в main-коде — 0
  (grep); закомментированного кода нет (все 12 java-файлов прочитаны);
  секретов нет.

## Нарушения

Нет.

## Замечания без блокировки

1. `self-check.md` п. 4: критерий T-06 исполнен как `./mvnw -B -pl
   process-gateway -am verify` вместо `./mvnw -B -pl process-gateway verify`
   из tasks.md. Обоснование валидное (process-ui — SNAPSHOT, не установлен в
   локальный репозиторий; `-am` — канонический реакторный эквивалент).
   Рекомендация для шага TESTING: тестировщику использовать `-am` (или
   предварительный `./mvnw -B install -DskipTests`) при по-модульных
   проверках.
2. `tomcat-embed-el` присутствует в jar gateway транзитивно
   (`spring-boot-starter-validation` ← starter-gateway-server-webflux) —
   это реализация EL, а не Tomcat-сервер; tomcat-embed-core/websocket
   отсутствуют (self-check п. 4, п. 3 ограничений). Действий не требует;
   зафиксировано для осведомлённости тестировщика.
3. Среда разработки: JDK 25.0.3 при `java.version=21` (компиляция с
   `--release 21`) — целевой уровень Java 21 соблюдён (NFR-03). Если в
   проекте потребуется строгий JDK 21 — задача для devops, не нарушение.
4. Процессное: Q-DEV-01 (зона edit разработчика не покрывала
   `artifacts/TASK-*/02-development/**`) — решение DEC-011 зафиксировано в
   `00-intake/decisions.md`, на дизайн и код не влияет.
