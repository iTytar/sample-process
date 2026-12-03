# Changes: devops, round-01 (доработка DEF-001, часть 2)

## Контекст

DEF-001 (blocker, AC-07): боевой `gateway-routes.yml` содержит только маршрут
`process-model-api` → process-model (8081). Маршрут к `process-engine` (8082)
отсутствовал, поэтому в runtime `/api/v1/processes/**` не проксировался на движок
(уходил в model → 404). Решение менеджера — DEC-009 (вариант A), часть 2: добавить
маршрут `process-engine-processes` в боевой `gateway-routes.yml`. Часть 1 (префикс
`spring.cloud.gateway.server.webflux.routes` в `application.yml`) выполняется
разработчиком отдельно и в данной доработке не затрагивалась.

## Что изменено

Только корневой `gateway-routes.yml`.

### Было

```yaml
spring:
  cloud:
    gateway:
      server:
        webflux:
          routes:
            - id: process-model-api
              uri: http://process-model:8081
              predicates:
                - Path=/api/v1/**
```

### Стало

```yaml
spring:
  cloud:
    gateway:
      server:
        webflux:
          routes:
            - id: process-engine-processes
              order: -1
              uri: http://process-engine:8082
              predicates:
                - Path=/api/v1/processes/**
            - id: process-model-api
              uri: http://process-model:8081
              predicates:
                - Path=/api/v1/**
```

## Обоснование

- Маршрут `process-engine-processes` (`/api/v1/processes/**` → `http://process-engine:8082`)
  добавлен **первым** в списке и получает явный `order: -1` (ADR-003, DEC-009) — чтобы
  гарантированно выигрывать у общего `/api/v1/**` при сопоставлении (Spring Cloud Gateway
  сортирует маршруты по возрастанию `order`; при равенстве — по порядку объявления).
- **Внутренний** адрес сети compose `http://process-engine:8082` (как `http://process-model:8081`),
  не `localhost`.
- Существующий `process-model-api` (**`/api/v1/**` → 8081**) сохранён без изменений —
  покрывает `/api/v1/tasks/**` (TASK-004).
- Код, `pom.xml`, `application.yml`, `*IT.java`, `src/**` не изменялись.

## Проверки

- YAML-валидность подтверждена парсером (`python3 -c yaml.safe_load(...)`): корректно,
  2 маршрута, `process-engine-processes` первый с `order=-1`.
