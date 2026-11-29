# ADR-006: process-gateway на Spring Cloud Gateway (WebFlux), Spring Cloud 2026.0.0

- Статус: принято
- Дата: 2026-11-29
- Основание: DEC-010 (требование пользователя: process-gateway — Spring Gateway,
  т.е. Spring Cloud Gateway)
- Связь: FR-05, NFR-03, ADR-001, ADR-004, design.md §4/§7/§8/§11/§12/§13/§19

## Контекст

DEC-010: пользователь потребовал, чтобы process-gateway использовал
Spring Gateway — **Spring Cloud Gateway** (реактивный API-шлюз на
Spring WebFlux). Текущая версия дизайна подключала gateway через
`spring-boot-starter-webmvc` (Spring MVC) — это несовместимо:
Spring Cloud Gateway работает только на WebFlux. Требуется сменить
стек web-слоя gateway и зафиксировать совместимую версию Spring Cloud
для Spring Boot 4.2.0 (DEC-004).

## Варианты

- A) Spring Cloud Gateway + WebFlux: `spring-cloud-starter-gateway-server-webflux`
  (release-трейн Spring Cloud, совместимый с Boot 4.2.0), без starter-webmvc.
- B) Оставить MVC-web (starter-webmvc) — противоречит DEC-010,
  Spring Cloud Gateway с MVC несовместим.

## Решение

A.

## Обоснование

- Требование пользователя (DEC-010): шлюз = маршрутизация, фильтры,
  реактивность; Spring Cloud Gateway — только WebFlux.
- Совместимая версия проверена по Maven Central (2026-11-29):
  - release-трейн **Spring Cloud 2026.0.0** — BOM
    `org.springframework.cloud:spring-cloud-dependencies:2026.0.0` содержит
    свойство `spring-boot.version=4.2.0` (трейн собран под Boot 4.2.0);
    внутри треина `spring-cloud-gateway.version=5.1.0`;
  - **`spring-cloud-starter-gateway-server-webflux:5.1.0`** существует и
    зависит (по своему pom) от `spring-boot-starter-webflux:4.2.0` —
    прямое подтверждение совместимости;
  - устаревший стартер `spring-cloud-starter-gateway` (старое имя)
    выпускался только до 4.3.x (линия Boot 3.x) — в 5.x/2026.0.x
    используется имя `spring-cloud-starter-gateway-server-webflux`
    (реактивная линия) / `spring-cloud-starter-gateway-server-webmvc`
    (MVC-линия, не наша).

## Зафиксированные версии

| Артефакт | Версия |
|---|---|
| `org.springframework.cloud:spring-cloud-dependencies` (BOM, import в корневом pom) | 2026.0.0 |
| `org.springframework.cloud:spring-cloud-starter-gateway-server-webflux` | 5.1.0 (из BOM, явная версия не указывается) |
| `spring-boot-starter-webflux` (транзитивно) | 4.2.0 |

## Последствия

- В process-gateway **нет** `spring-boot-starter-webmvc` и Spring MVC;
  web-слой — Spring WebFlux, встроенный сервер — **Netty** (по умолчанию).
- Маршрутизация настраивается через `spring.cloud.gateway.routes`
  (`application.yml`, design.md §11.1); в скелете — пустой placeholder-список.
- Статическая отдача `GET /` (index.html из process-ui) работает через
  WebFlux static resource handling — ADR-004 подтверждён, API-контракт
  (design.md §13) не меняется.
- Actuator: `spring-boot-starter-actuator` без изменений (реактивные
  эндпоинты health/info).
- Тесты: unit-тест `GatewayApplicationTests` — `@SpringBootTest`
  (web-окружение по умолчанию для WebFlux — реактивное mock-окружение)
  с `contextLoads()`; интеграционные тесты тестировщика — `WebTestClient`
  (MockMvc в WebFlux недоступен), **контракт проверки (пути, коды,
  подстроки) не меняется** (design.md §19.2).
- БOM Spring Cloud импортируется в `dependencyManagement` корне
  (design.md §7); модульные pom не указывают Cloud-версии.
- Реактивная модель исключает MVC-механизмы в будущих задачах модуля
  (валидация/обработка ошибок — реактивные эквиваленты).
