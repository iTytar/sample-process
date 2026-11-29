# ADR-003: Spring Boot 4.2.0 (4.x) вместо 3.x и последствия для кода

- Статус: принято (версия зафиксирована DEC-004); раздел «Последствия»
  поправлен ревизией DEC-010 (ADR-006) — web-стек gateway: WebFlux
- Дата: 2026-11-29
- Связь: NFR-03, FR-05

## Контекст

Стек по умолчанию (`references/stacks/java-spring.md`) предполагает
Spring Boot 3.x. Пользователь явно выбрал «Java 21 + Spring Boot 4.x» —
осознанное отклонение, зафиксировано DEC-004 (4.2.0, проверено по Maven
Central 2026-11-29).

## Варианты

- A) Spring Boot 3.5.x — версия по стеку, максимум совместимости с примерами.
- B) Spring Boot 4.2.0 — по DEC-004.

## Решение

B (обязательный DEC-004).

## Обоснование

Решение пользователя; 4.x — актуальная стабильная ветка.

## Последствия (отличия 4.x от 3.x, подтверждённые по Maven Central)

1. **`spring-boot-starter-web` — deprecated** в пользу
   `spring-boot-starter-webmvc` (описание артефакта 4.2.0: «deprecated in
   favor of spring-boot-starter-webmvc»). **Поправка (DEC-010, ADR-006):**
   process-gateway использует реактивный стек —
   `spring-cloud-starter-gateway-server-webflux` (транзитивно
   `spring-boot-starter-webflux:4.2.0`); starter-webmvc в проекте
   отсутствует.
2. Spring Boot 4 построен на **Spring Framework 7**; часть документации и
   примеров про 3.x неприменима. Базовые механизмы скелета
   (`SpringApplication.run`, `@SpringBootApplication`, `application.yml`,
   `@SpringBootTest`) сохраняются; web-тестирование gateway —
   `WebTestClient` (MockMvc доступен только для MVC, не используется —
   ADR-006).
3. JSON-стек Boot 4 — Jackson 3 (`tools.jackson`): влияет на будущие
   REST-задачи, не на скелет (в скелете JSON используется только
   `/actuator/health`).
4. Проверено наличие на Central: `spring-boot-starter-parent:4.2.0`,
   `spring-boot-starter-webmvc:4.2.0`, `spring-boot-starter-actuator:4.2.0`,
   `spring-boot-starter-webflux:4.2.0`,
   `spring-cloud-dependencies:2026.0.0`,
   `spring-cloud-starter-gateway-server-webflux:5.1.0`.

## Риски

Мелкие расхождения API при запуске smoke-тестов; при обнаружении
разработчик фиксирует расхождение в `questions-to-manager.md`, а не
«чинит» молча.
