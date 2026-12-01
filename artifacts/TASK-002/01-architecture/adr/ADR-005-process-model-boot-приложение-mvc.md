# ADR-005: process-model — библиотека → Spring Boot-приложение; веб-стек Spring MVC

- Статус: принято
- Дата: 2026-12-01
- Связь: DEC-006 (REST API, порт 8081), FR-05, design.md §3, §4

## Контекст

По DEC-005 TASK-001 `process-model` создавался как библиотека (jar-скелет),
«потенциально самостоятельный сервис». Теперь (DEC-006) он обязан стать
Spring Boot-приложением с REST API на порту 8081. Нужно зафиксировать:
(1) механику превращения модуля; (2) веб-стек — MVC или WebFlux.

## Варианты

(1) Механика превращения — единственная стандартная:

- dependencies: web/JPA/validation/actuator-стартеры + H2 + Flyway
  (design.md §3.1);
- main class `ModelApplication`;
- `spring-boot-maven-plugin` (goal `repackage` из pluginManagement
  starter-parent) → исполняемый fat-jar; `packaging` остаётся `jar`.

Альтернативы нет (эволюция модуля уже предусмотрена TASK-001 §4:
«когда model/engine станут отдельными сервисами, добавляются
`spring-boot-starter-*`, application class и `repackage` — схема модулей
не меняется»).

(2) Веб-стек:

- A) **Spring MVC** — `spring-boot-starter-webmvc` (Boot 4; `starter-web`
  deprecated, ADR-003 TASK-001), Tomcat, servlet.
- B) Spring WebFlux — как в `process-gateway` (ADR-006 TASK-001).

## Решение

(1) Как описано выше (design.md §3). (2) **MVC (A)**.

## Обоснование

- `process-model` — синхронная связка «REST-контроллер → JPA-сервис →
  блокирующий H2». WebFlux-сервер с блокирующими вызовами БД держит
  event-loop-треды в ожидании — антипаттерн; для такого профиля MVC —
  стандарт.
- Независимость модулей (DEC-005) означает, что `process-model` не
  наследует стек gateway'я: каждый модуль выбирает стек по своему профилю.
- В Boot 4 MVC-стартёр — `spring-boot-starter-webmvc` (именно он
  подключается; `starter-web` не использовать — deprecated,
  ADR-003 TASK-001).
- Тестирование: MockMvc/TestRestClient доступны (MVC); IT-контракт
  (design.md §14.2) не зависит от конкретного HTTP-клиента тестировщика.

## Последствия

- В `process-model` появляется Tomcat (встроенный) и servlet-стек —
  впервые в проекте; gateway (WebFlux/Netty) не затрагивается.

> **Замечание (ревизия 2, DEC-014, 2026-12-01):** решение о
> превращении в Boot-приложение и выборе Spring MVC **не изменено**.
> Изменён набор зависимостей механики (design.md §3.1): Flyway-модули
> (`spring-boot-starter-flyway`, `flyway-core`) удалены — схема БД
> управляется Hibernate `ddl-auto=update` (ADR-007).
- `spring-boot-maven-plugin` теперь и в `process-model`: `mvn package`
  строит fat-jar; для будущих потребителей «process-model как библиотека»
  используется `*.jar.original` (межмодульных потребителей пока нет —
  DEC-005).
- Порт 8081 зафиксирован в `application.yml` (DEC-006), переопределяется
  `SERVER_PORT`.
- Ограничение: `process-model` не должен зависеть от других модулей
  `net.tyt.process` (проверка — `mvn -B dependency:tree`, как AC-04
  TASK-001).
