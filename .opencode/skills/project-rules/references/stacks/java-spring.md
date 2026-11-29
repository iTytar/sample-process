# Стек: Java, Maven, Spring Boot

Сменный модуль регламента. Если проект не на Java/Spring, добавь свой файл в `references/stacks/` и укажи его в задаче.

## Базовые требования

- Java 21 (или версия, зафиксированная в проекте).
- Maven 3.9+ или Maven Wrapper.
- Spring Boot 3.x.
- Все команды запускаются из корня проекта.

## Структура проекта

```text
pom.xml
mvnw
mvnw.cmd
.mvn/wrapper/
src/
├── main/
│   ├── java/<group>/<artifact>/
│   │   ├── config/
│   │   ├── controller/
│   │   ├── service/
│   │   ├── repository/
│   │   ├── domain/
│   │   ├── dto/
│   │   ├── mapper/
│   │   └── exception/
│   └── resources/
│       ├── application.yml
│       ├── application-local.yml
│       └── db/migration/
└── test/
    ├── java/<group>/<artifact>/
    │   ├── .../*Test.java        # unit, зона разработчика
    │   └── .../*IT.java          # интеграционные, зона тестировщика
    └── resources/
        ├── application-test.yml
        └── it/                   # ресурсы интеграционных тестов
```

## Правила кода

- Внедрение зависимостей — через конструктор, поля не инжектить.
- DTO не смешивать с сущностями; маппинг — явный.
- Валидация входа — Bean Validation (`@Valid`, `@NotNull`, `@Size`, ...).
- Ошибки — через `@ControllerAdvice` и единый формат ответа; не отдавать стектрейсы.
- Транзакции — на уровне сервиса, границы явные.
- Конфигурация — через `@ConfigurationProperties`, не через россыпь `@Value`.
- Секреты — только через переменные окружения/внешнюю конфигурацию, не в git.
- Логи — структурированные, без PII и секретов.
- Публичные методы сервисов покрываются unit-тестами.

## Maven: surefire и failsafe

Обязательная конфигурация, чтобы unit- и интеграционные тесты не смешивались:

```xml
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
```

Если failsafe отсутствует — разработчик добавляет его в рамках задачи. Тестировщик `pom.xml` не правит, а задаёт вопрос менеджеру.

## Тестовая пирамида

| Уровень | Кто пишет | Инструменты | Что проверяет |
|---|---|---|---|
| Unit | developer | JUnit 5, Mockito, AssertJ | логика сервисов, маппинг, валидация |
| Integration | tester | `@SpringBootTest`, MockMvc/WebTestClient | API, БД, транзакции, безопасность |
| E2E (при необходимости) | tester | Testcontainers, реальные зависимости | сквозные сценарии |

- Unit-тесты: быстрые, без Spring-контекста, если он не нужен.
- Интеграционные: поднимают контекст, используют Testcontainers для БД, а не H2, если дизайн требует реальную СУБД.
- Тесты не должны зависеть от порядка запуска и внешней сети без явной пометки.

## Обязательные команды

```bash
mvn -B verify          # полная проверка: unit + integration
mvn -B test            # только unit
mvn -B -DskipTests package
```

Для анализа зависимостей:

```bash
mvn dependency:tree
```

## Критерии качества

- Сборка зелёная на чистом клоне.
- Нет новых предупреждений компилятора, которые проект считает ошибками.
- Нет `System.out.println` в main-коде.
- Нет закомментированного кода и `TODO` без задачи.
- Нет секретов и реальных данных в тестах.
- Миграции БД идемпотентны и версионированы.
- API-ошибки соответствуют контракту из `design.md`.

## Частые ошибки

- Тестировщик правит `src/main` или unit-тесты — запрещено.
- Разработчик пишет `*IT.java` — запрещено, это зона тестировщика.
- Тест «зеленеет» из-за отключения проверки или `@Disabled` без `DEC-...`.
- H2 вместо реальной БД, если дизайн требует PostgreSQL.
- Секреты в `application.yml`, закоммиченные в git.
- Интеграционные тесты не запускаются в `mvn verify` из-за отсутствия failsafe.
- Маскировка дефекта в тесте вместо фиксации `DEF-...`.
