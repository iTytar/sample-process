# Design: TASK-001 — структура многомодульного Maven-проекта

- Роль: architect
- Раунд: 01
- Ревизия: 1 (2026-11-29, основание DEC-010): process-gateway — Spring Cloud Gateway
  на реактивном стеке (WebFlux); зафиксирован Spring Cloud 2026.0.0 (gateway 5.1.0).
  Обновлены разделы: §1, §4, §7, §8, §11, §12, §13, §19, §21, §22; ADR-004; ADR-006;
  tasks.md (T-06).
- Входы: `00-intake/requirements.md`, `00-intake/decisions.md` (DEC-002..DEC-008), `AGENTS.md`, `references/stacks/java-spring.md`
- Статус: READY_FOR_DEVELOPMENT (см. `step.json`)

## 1. Контекст и цели

Создать в корне репозитория `sample-process` (путь:
`/home/region.cbr.ru/69tytaria/projects/github/sample-process`) многомодульный
Maven-проект с четырьмя модулями: `process-gateway`, `process-ui`,
`process-model`, `process-engine`. Задача — **только скелет**: pom'ы, пакетная
структура, минимальный исполняемый каркас. Бизнес-логики нет (явно вне scope).

Стек: Java 21, Spring Boot 4.2.0 (DEC-004, проверено по Maven Central
2026-11-29: артефакты 4.2.0 присутствуют), Spring Cloud 2026.0.0
(release-трейн; `spring-cloud-gateway` 5.1.0; DEC-010, проверено по Maven
Central 2026-11-29), Maven 3.9.16 (wrapper), groupId `net.tyt.process` (DEC-003).

## 2. Границы решения и что вне scope

Входит:

- корневой `pom.xml` (packaging `pom`) и 4 модуля-дочерей;
- Maven Wrapper, `.gitignore`;
- пакетная структура под будущий код (FR-04);
- один исполняемый Spring Boot-модуль (`process-gateway`) с минимальным
  каркасом: application class, `application.yml`, smoke-тесты;
- отдача gateway'ем статического содержимого `process-ui` (ADR-004).

Вне scope (по requirements.md):

- бизнес-логика процессов (движок, API, UI-экраны);
- базы данных, миграции, инфраструктура (Docker/CI/CD);
- E2E-сценарии;
- запуск приложений и деплой в рамках задачи (проверка — через `mvn`).

## 3. Схема модулей и зависимостей

```text
                 net.tyt.process:process-parent (packaging: pom)
                 ┌────────────────────────────────────────────────────┐
                 │                                                    │
                 ▼                ▼               ▼              ▼    │
          process-gateway   process-ui     process-model   process-engine
          (jar, Spring      (jar,          (jar,           (jar,
           Boot app)        библиотека)    библиотека)     библиотека)
                 │
                 └────────────┘  единственная межмодульная зависимость:
                                 process-gateway → process-ui (compile)
```

- `process-model`, `process-engine`, `process-gateway` — **взаимно независимы**
  (DEC-005). Ни один из них не зависит от другого.
- Единственная межмодульная зависимость: `process-gateway` → `process-ui`
  (DEC-005).
- Никаких межмодульных зависимостей в `test`-scope тоже быть не должно.

Проверка (AC-04): `mvn -B dependency:tree` в каждом модуле + review архитектора:
в `process-ui`, `process-model`, `process-engine` поддерево `net.tyt.process`
пусто; в `process-gateway` — ровно одна ветка `net.tyt.process:process-ui`.

## 4. Типы модулей (ADR-001)

| Модуль | Тип | packaging | spring-boot-maven-plugin | Обоснование |
|---|---|---|---|---|
| process-gateway | **Spring Boot-приложение (WebFlux) + Spring Cloud Gateway** | jar | да, goal `repackage` | Единственная точка входа: реактивный API-шлюз (Spring Cloud Gateway на WebFlux, DEC-010), отдаёт UI и будущие API (DEC-002, DEC-005). |
| process-ui | библиотека (jar) | jar | нет | По DEC-002/DEC-005 ui — зависимость gateway; самостоятельный рантайм не нужен. |
| process-model | библиотека (jar) | jar | нет | «Потенциально самостоятельный сервис» (DEC-005) — в будущем; для скелета — библиотека. |
| process-engine | библиотека (jar) | jar | нет | То же. |

Эволюция: когда model/engine станут отдельными сервисами, в отдельной задаче
добавляются `spring-boot-starter-*`, application class и `repackage` — схема
модулей не меняется.

Примечание (DEC-010): process-gateway работает на реактивном стеке
(Netty + Spring WebFlux + Spring Cloud Gateway); **Spring MVC (starter-webmvc)
в gateway отсутствует** — Spring Cloud Gateway несовместим с MVC (ADR-006).

## 5. Пакетная структура (критерий AC-05)

Базовый пакет каждого модуля: `net.tyt.process.<module>` (DEC-003).
Пакеты, в которых пока нет класса, содержат ровно один файл
`package-info.java` (git не хранит пустые каталоги; `package-info` —
стандартный плейсхолдер с javadoc-комментарием о назначении пакета).

### process-gateway

```text
net.tyt.process.gateway
├── GatewayApplication.java      # @SpringBootApplication, main()
├── config/                      # (package-info.java) будущие @Configuration/@ConfigurationProperties
└── web/                         # (package-info.java) будущие контроллеры, фильтры
```

### process-ui

```text
net.tyt.process.ui
└── ModuleInfo.java              # финальный класс-константа: NAME = "process-ui"
```

(Без подпакетов: в скелете ui — статические ресурсы + плейсхолдер-класс.)

### process-model

```text
net.tyt.process.model
├── ModuleInfo.java              # NAME = "process-model"
└── domain/                      # (package-info.java) будущие доменные модели
```

### process-engine

```text
net.tyt.process.engine
├── ModuleInfo.java              # NAME = "process-engine"
└── service/                     # (package-info.java) будущая логика движка
```

Содержание `ModuleInfo.java` (одна и та же форма во всех трёх библиотеках):

```java
package net.tyt.process.model; // (соответственно ui / engine)

/** Идентификатор модуля. Заменяется реальным кодом в будущих задачах. */
public final class ModuleInfo {
    public static final String NAME = "process-model"; // process-ui / process-engine

    private ModuleInfo() {
    }
}
```

## 6. Layout каталогов (полное дерево репозитория после разработки)

```text
sample-process/
├── .gitignore
├── .mvn/
│   └── wrapper/
│       └── maven-wrapper.properties      # distributionUrl: apache-maven-3.9.16
├── mvnw
├── mvnw.cmd
├── pom.xml                               # process-parent, packaging=pom
├── AGENTS.md                             # (уже есть, не трогаем)
├── opencode.jsonc                        # (уже есть, не трогаем)
├── artifacts/                            # (уже есть, не трогаем)
├── .opencode/                            # (уже есть, не трогаем)
├── process-gateway/
│   ├── pom.xml
│   └── src/
│       ├── main/
│       │   ├── java/net/tyt/process/gateway/
│       │   │   ├── GatewayApplication.java
│       │   │   ├── config/package-info.java
│       │   │   └── web/package-info.java
│       │   └── resources/
│       │       └── application.yml
│       └── test/java/net/tyt/process/gateway/
│           └── GatewayApplicationTests.java
├── process-ui/
│   ├── pom.xml
│   └── src/
│       ├── main/
│       │   ├── java/net/tyt/process/ui/
│       │   │   └── ModuleInfo.java
│       │   └── resources/
│       │       └── static/
│       │           └── index.html
│       └── test/java/net/tyt/process/ui/
│           └── ModuleInfoTest.java
├── process-model/
│   ├── pom.xml
│   └── src/
│       ├── main/
│       │   ├── java/net/tyt/process/model/
│       │   │   ├── ModuleInfo.java
│       │   │   └── domain/package-info.java
│       │   └── resources/
│       │       └── .gitkeep
│       └── test/java/net/tyt/process/model/
│           └── ModuleInfoTest.java
└── process-engine/
    ├── pom.xml
    └── src/
        ├── main/
        │   ├── java/net/tyt/process/engine/
        │   │   ├── ModuleInfo.java
        │   │   └── service/package-info.java
        │   └── resources/
        │       └── .gitkeep
        └── test/java/net/tyt/process/engine/
            └── ModuleInfoTest.java
```

`src/main/resources` присутствует во всех модулях (FR-02); там, где ресурсов
нет, каталог фиксируется `.gitkeep`. `src/test/resources` в скелете не нужен
(тестировщик при добавлении `*IT` создаёт `src/test/resources/it/` в своей зоне).

## 7. Корневой pom (ADR-005)

- `groupId`: `net.tyt.process` (DEC-003); `artifactId`: `process-parent`;
  `version`: `0.0.1-SNAPSHOT`; `packaging`: `pom`.
- **Родитель — `org.springframework.boot:spring-boot-starter-parent:4.2.0`**
  (не импорт BOM). Обоснование — ADR-005: единый источник версий зависимостей
  и плагинов (maven-compiler-plugin с `release=${java.version}`,
  surefire/failsafe, spring-boot-maven-plugin с готовым execution `repackage`).
- `properties`: `java.version=21` (DEC-004) — starter-parent передаёт это в
  maven-compiler-plugin (`<release>`), отдельная конфигурация компилятора не
  нужна.
- `modules`: ровно четыре — `process-gateway`, `process-ui`, `process-model`,
  `process-engine` (AC-03). Порядок в списке не важен.
- `dependencyManagement`: импорт BOM
  `org.springframework.cloud:spring-cloud-dependencies:2026.0.0`
  (release-трейн Spring Cloud 2026.0.x; в BOM зафиксировано
  `spring-boot.version=4.2.0` — проверено по Maven Central, DEC-010).
  BOM размещается в `dependencyManagement` **корне**, а не в модулях:
  starter-parent не знает версий Spring Cloud, а единая точка управления
  версиями Cloud-артефактов наследуется всеми модулями (в текущем скелете
  Cloud использует только gateway, но размещение в корне снимает с
  модульных pom любые Cloud-версии):

```xml
<dependencyManagement>
  <dependencies>
    <dependency>
      <groupId>org.springframework.cloud</groupId>
      <artifactId>spring-cloud-dependencies</artifactId>
      <version>2026.0.0</version>
      <type>pom</type>
      <scope>import</scope>
    </dependency>
  </dependencies>
</dependencyManagement>
```

- `build/plugins` (наследуется всеми модулями; версии плагинов даёт
  starter-parent):

```xml
<build>
  <plugins>
    <plugin>
      <groupId>org.apache.maven.plugins</groupId>
      <artifactId>maven-surefire-plugin</artifactId>
      <configuration>
        <excludes>
          <exclude>**/*IT.java</exclude>
        </excludes>
      </configuration>
    </plugin>
    <plugin>
      <groupId>org.apache.maven.plugins</groupId>
      <artifactId>maven-failsafe-plugin</artifactId>
      <executions>
        <execution>
          <goals>
            <goal>integration-test</goal>
            <goal>verify</goal>
          </goals>
        </execution>
      </executions>
      <configuration>
        <includes>
          <include>**/*IT.java</include>
        </includes>
      </configuration>
    </plugin>
  </plugins>
</build>
```

(Требование `references/stacks/java-spring.md`: unit-тесты идут в surefire,
`*IT` — только в failsafe; failsafe без `*IT`-файлов завершается успешно.)

## 8. Помодульные pom

Общее: `parent = net.tyt.process:process-parent:0.0.1-SNAPSHOT`
(`relativePath ../pom.xml`), `packaging = jar`, версия наследуется.

- **process-ui / process-model / process-engine**: зависимости только
  `org.springframework.boot:spring-boot-starter-test` (scope `test`) —
  единый источник JUnit 5 + AssertJ, версии из BOM. Зависимостей
  `compile` нет (ADR-002).
- **process-gateway**:

```xml
<dependencies>
  <dependency>
    <groupId>net.tyt.process</groupId>
    <artifactId>process-ui</artifactId>
    <version>${project.version}</version>
  </dependency>
  <dependency>
    <groupId>org.springframework.cloud</groupId>
    <artifactId>spring-cloud-starter-gateway-server-webflux</artifactId>
  </dependency>
  <dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-actuator</artifactId>
  </dependency>
  <dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-test</artifactId>
    <scope>test</scope>
  </dependency>
</dependencies>
<build>
  <plugins>
    <plugin>
      <groupId>org.springframework.boot</groupId>
      <artifactId>spring-boot-maven-plugin</artifactId>
    </plugin>
  </plugins>
</build>
```

Важно (Boot 4.x / Cloud 2026.0.x): шлюз подключается через
**`spring-cloud-starter-gateway-server-webflux`** (версия 5.1.0 из BOM
`spring-cloud-dependencies:2026.0.0`; явная версия в модульном pom не
указывается). Стартер **транзитивно** тянет `spring-boot-starter-webflux:4.2.0`
(подтверждено по pom стартера 5.1.0 на Maven Central). `spring-boot-starter-webmvc`
**не добавляется** — Spring Cloud Gateway несовместим с Spring MVC (ADR-006);
в 4.x стартер `spring-boot-starter-web` в любом случае deprecated. Устаревший
стартер `spring-cloud-starter-gateway` (старое имя, выпускался до 4.3.x) в
линии 5.x не используется. Actuator: `spring-boot-starter-actuator:4.2.0`
работает без изменений в реактивном контексте (эндпоинты экспонируются через
WebFlux). Execution `repackage` у spring-boot-maven-plugin уже определён в
pluginManagement starter-parent — явное execution дублировать не нужно.

## 9. Maven Wrapper (NFR-03)

- Плагин: `org.apache.maven.plugins:maven-wrapper-plugin` (3.3.x), вызов из
  корня: `mvn -N wrapper:wrapper -Dmaven=3.9.16 -Dtype=only-script`
  (явная GAV-привязка, чтобы не зависеть от версии плагина в окружении).
- Результат: `mvnw`, `mvnw.cmd`, `.mvn/wrapper/maven-wrapper.properties`
  (`distributionUrl` → apache-maven-3.9.16; формат `only-script` — без
  `maven-wrapper.jar`).
- Зафиксирована версия **Maven 3.9.16** (последний 3.9.x на Central;
  требование «Maven 3.9+»).
- Все команды сборки выполняются из корня через `./mvnw` (NFR-05).
- Запасной вариант, если в окружении разработчика нет локального `mvn`:
  скачать дистрибутив apache-maven-3.9.16 и вызвать плагин из него —
  фиксировать в `changes.md`.

## 10. .gitignore (корень репозитория)

```gitignore
# Сборочный мусор
target/
*.log

# IDE / ОС
.idea/
*.iml
.vscode/
.DS_Store
```

`artifacts/`, `.opencode/` и артефакты процесса **не** исключаются
(требование `references/artifact-contract.md`: в `.gitignore` только сборочный
мусор).

## 11. Минимальный исполняемый каркас

### 11.1 process-gateway

`GatewayApplication.java`:

```java
package net.tyt.process.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class GatewayApplication {
    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }
}
```

`src/main/resources/application.yml`:

```yaml
spring:
  application:
    name: process-gateway

  cloud:
    gateway:
      routes: []          # placeholder: в скелете маршрутов нет

server:
  port: 8080

management:
  endpoints:
    web:
      exposure:
        include: health,info
```

- Реактивный контекст: встроенный сервер — **Netty** (WebFlux, значение по
  умолчанию), Tomcat отсутствует.
- `spring.cloud.gateway.routes: []` — **пустой placeholder-список маршрутов**
  (решение: не «один локальный маршрут»). Обоснование: в скелете нет ни
  одного целевого сервиса для маршрутизации, а `GET /` обслуживает не
  gateway-маршрут, а статический ресурс-хендлер WebFlux (ADR-004). Локальный
  `forward:`-маршрут в WebFlux добавил бы сложность и поверхность для
  конфликтов без пользы для скелета (ADR-006); маршруты добавляются
  отдельной задачей. Пустой список фиксирует в конфигурации, что шлюз
  настроен, но маршрутов пока нет.
- Порт: **8080** по умолчанию; переопределяется переменной окружения
  `SERVER_PORT` (стандартный механизм Boot, отдельной конфигурации не нужно).
- Секретов в `application.yml` нет (NFR-04); `application-local.yml` не
  создаётся.

### 11.2 process-ui — статические ресурсы

`src/main/resources/static/index.html` — плейсхолдер-страница; **обязательно**
содержит строку `process-ui` (на неё ссылаются IT-проверки тестировщика):

```html
<!doctype html>
<html lang="ru">
<head>
  <meta charset="utf-8">
  <title>process-ui</title>
</head>
<body>
  <h1>process-ui</h1>
  <p>Скелет модуля process-ui. Страницу отдаёт process-gateway.</p>
</body>
</html>
```

## 12. Как gateway отдаёт содержимое модуля ui (ADR-004)

Механизм — **стандартная статическая отдача Spring Boot из classpath
(реактивная, WebFlux)**: ресурсы `process-ui/src/main/resources/static/*`
попадают в jar модуля ui, a jar ui — на classpath gateway (зависимость
`compile`); auto-configuration WebFlux по умолчанию отдаёт
`classpath:/static/index.html` по пути `/` (статические ресурс-локации
`classpath:/static/` и welcome-страница работают в WebFlux аналогично MVC).
Никаких контроллеров, template engine и дополнительной конфигурации в
скелете нет. Совместимость с реактивным стеком подтверждена — ADR-006.

Альтернативы (Thymeleaf в ui, frontend-maven-plugin/SPA) отклонены — см. ADR-004.

## 13. API-контракт (скелет)

| Метод | Путь | Ответ | Примечание |
|---|---|---|---|
| GET | `/` | `200`, `text/html` — `index.html` из process-ui | статическая отдача (ADR-004) |
| GET | `/actuator/health` | `200`, JSON `{"status":"UP"}` | Actuator, только `health`,`info` |

Оба эндпоинта обслуживаются реактивным стеком (WebFlux/Netty).
Других эндпоинтов в скелете нет. DTO, валидация и единый формат ошибок
(в WebFlux — реактивными механизмами, `@ControllerAdvice` не применяется)
появятся вместе с API-задачей — в скелете не создаются.

## 14. Модель данных, миграции, транзакции

Не применимо: БД в scope нет (requirements.md, «Вне scope»). Схем данных,
миграций и транзакционных границ в скелете нет; в будущих задачах
пересматриваются отдельным ADR.

## 15. Безопасность и разграничение доступа

- Секретов и реальных данных в коде и конфигурации нет (NFR-04).
- Actuator: наружу экспонируются только `health` и `info`; остальные
  эндпоинты (`env`, `beans`, ...) остаются недоступны — защита по умолчанию
  Boot (sensitive-эндпоинты не экспонируются).
- Аутентификация/авторизация в скелете не вводится (отсутствуют защищаемые
  данные и API); при появлении API — отдельная задача и ADR.
- `git push` запрещён всем ролям (AGENTS.md) — ограничение процесса, не кода.

## 16. Конфигурация и окружения

- Единственный профиль: `default` (`application.yml`). Профилей `local`/`prod`
  в скелете нет.
- Переопределение при запуске: стандартные внешние переменные Boot
  (`SERVER_PORT` и т.п.); секретов нет.

## 17. Наблюдаемость

- Health: `GET /actuator/health` (Actuator, `health` + `info`).
- Логи: стандартный logging Boot (Logback), уровень по умолчанию `INFO`;
  в логах нет PII/секретов (в скелете логирует только рантайм Boot).
  Структурированные (JSON) логи — вне scope.
- Метрики: собираются Micrometer через `spring-boot-starter-actuator`
  (по умолчанию без экспозиции наружу) — достаточно для скелета.

## 18. Нефункциональные требования — как достигаются

| NFR | Механизм |
|---|---|
| NFR-01 | T-07: `./mvnw -B -DskipTests package` из корня → BUILD SUCCESS, 4 модуля (AC-01). |
| NFR-02 | T-07: `./mvnw -B verify` из корня → BUILD SUCCESS; unit-тесты в surefire, `*IT` в failsafe (раздел 19). |
| NFR-03 | Java 21 (`java.version=21`), Boot 4.2.0 (starter-parent), Maven 3.9.16 (wrapper, раздел 9). |
| NFR-04 | `application.yml` без секретов; тесты не используют реальные данные. |
| NFR-05 | Все команды (T-07, self-check) выполняются из корня проекта через `./mvnw`. |

## 19. Требования к тестам

### 19.1 Unit-тесты (зона разработчика, surefire, без `*IT`)

| Модуль | Тест | Что проверяет |
|---|---|---|
| process-gateway | `GatewayApplicationTests` — `@SpringBootTest`, метод `contextLoads()` | Контекст Boot-приложения на реактивном стеке (WebFlux, mock-окружение) стартует; зависимости от process-ui и Spring Cloud Gateway не ломают bean-контейнер (smoke). |
| process-ui | `ModuleInfoTest` (JUnit 5 + AssertJ) | `ModuleInfo.NAME == "process-ui"` и ресурс `static/index.html` присутствует в classpath (`getClass().getClassLoader().getResource("static/index.html") != null`). |
| process-model | `ModuleInfoTest` | `ModuleInfo.NAME == "process-model"`. |
| process-engine | `ModuleInfoTest` | `ModuleInfo.NAME == "process-engine"`. |

Правила: unit-тесты без Spring-контекста, кроме smoke-теста gateway;
JUnit 5 + AssertJ (из `spring-boot-starter-test`); `System.out.println` не
использовать; тесты не зависят от сети и порядка.

### 19.2 Интеграционные тесты (зона тестировщика, failsafe, `*IT.java`)

В раунде разработки **не создаются** (разработчику писать `*IT.java`
запрещено). В шаге TESTING тестировщик запланирует минимум:

- `GatewayWebIT` (process-gateway, `@SpringBootTest(webEnvironment = RANDOM_PORT)`
  + `WebTestClient` — MockMvc предназначен только для Spring MVC и в WebFlux
  недоступен):
  - `GET /` → `200`, тело содержит `process-ui` (проверка ADR-004: ui отдаёт
    gateway через classpath);
  - `GET /actuator/health` → `200`.

**Контракт проверки (пути, коды, подстроки) переходом на WebFlux не
меняется** (ADR-006); меняется только механизм — `WebTestClient` вместо
MockMvc. Если в Boot 4.2.0 / Cloud 2026.0.0 место какого-либо из
перечисленных классов/аннотаций изменилось — тестировщик использует
эквивалентный механизм, но контракт остаётся как в разделе 13 и здесь.

## 20. Трассировка требований

| Требование | Где в дизайне | Задачи |
|---|---|---|
| FR-01 (родительский pom, 4 модуля) | §7 | T-02 |
| FR-02 (pom каждого модуля, стандартный layout) | §6, §8 | T-03..T-06 |
| FR-03 (схема зависимостей DEC-005) | §3, ADR-002 | T-06, T-07 |
| FR-04 (пакетная структура) | §5 | T-03..T-06 |
| FR-05 (Boot-каркас в модулях-приложениях, groupId) | §4, §11, ADR-001 | T-06 |
| NFR-01..NFR-05 | §18 | T-02, T-07 |
| AC-01 | §18 | T-07 |
| AC-02 | §18, §19 | T-07 |
| AC-03 | §7 | T-02, T-07 |
| AC-04 | §3 | T-06, T-07 |
| AC-05 | §5, §6 | T-03..T-06 |

## 21. ADR

| ADR | Тема |
|---|---|
| ADR-001 | Типы модулей: одно Boot-приложение (gateway) + три библиотеки |
| ADR-002 | Схема независимости модулей (DEC-005): только gateway → ui |
| ADR-003 | Spring Boot 4.2.0 (4.x) и его отличие от 3.x: starter-webmvc, Jackson 3 |
| ADR-004 | Gateway отдаёт ui через статические classpath-ресурсы (без template engine) |
| ADR-005 | Корневой pom: parent = spring-boot-starter-parent (vs BOM-импорт) |
| ADR-006 | process-gateway на Spring Cloud Gateway (WebFlux), Spring Cloud 2026.0.0 — DEC-010 |

## 22. Риски и снижение

| Риск | Влияние | Снижение |
|---|---|---|
| Spring Boot 4.x — новый majeur; часть документации/примеров про 3.x неприменима | Возможны мелкие отклонения API при запуске smoke-тестов | ADR-003 фиксирует подтверждённые факты (наличие артефактов 4.2.0, deprecated starter-web); разработчик при расхождении фиксирует его в `questions-to-manager.md`, а не отклоняется молча |
| Совместимость Spring Cloud и Boot 4 (риск пересмотра DEC-010) | Рассинхрон release-трейна Cloud и версии Boot может уронить сборку или автоконфигурацию шлюза | **Проверено/зафиксировано** (ADR-006): BOM `spring-cloud-dependencies:2026.0.0` содержит `spring-boot.version=4.2.0`; `spring-cloud-starter-gateway-server-webflux:5.1.0` зависит от `spring-boot-starter-webflux:4.2.0` (Maven Central, проверка 2026-11-29) |
| В окружении разработчика может не быть локального `mvn` для генерации wrapper | Блокирует T-02 | Запасной вариант в §9 (дистрибутив apache-maven-3.9.16) |
| `git config user.name/user.email` не заданы | Коммиты менеджера упадут | T-01 проверяет и фиксирует; при отсутствии — вопрос менеджеру |
| Порт 8080 занят при ручном запуске gateway | Не влияет на сборку (AC не требуют запуска) | `SERVER_PORT` (§11.1) |
| Пустые jar модулей-библиотек (только 1–2 класса) | Визуально «мало» | Это намеренный скелет; FR-04/FR-05 закрыты, AC-05 — по §5 |
