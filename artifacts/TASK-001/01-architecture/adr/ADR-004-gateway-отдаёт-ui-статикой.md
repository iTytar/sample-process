# ADR-004: Gateway отдаёт содержимое process-ui через статические classpath-ресурсы

- Статус: принято; подтверждено для реактивного стека WebFlux (ADR-006, DEC-010, 2026-11-29)
- Дата: 2026-11-29
- Связь: DEC-002, DEC-005, FR-03, FR-05

## Контекст

process-ui — Java Maven-модуль (DEC-002), зависимость process-gateway
(DEC-005). Нужно решить, как gateway «отдаёт содержимое» ui.

## Варианты

- A) Статические ресурсы: `process-ui/src/main/resources/static/*` упаковываются
  в jar модуля ui; gateway отдаёт их стандартным статическим ресурс-хендлером
  Spring Boot (`classpath:/static/index.html` → `GET /`). Без контроллеров и
  template engine. Механизм не зависит от MVC/WebFlux: в обоих стеках Boot
  использует статические ресурс-локации classpath.
- B) Template engine (Thymeleaf): ui несёт шаблоны, gateway подключает
  `spring-boot-starter-thymeleaf` и контроллеры-рендереры.
- C) SPA-пакетирование (frontend-maven-plugin / готовый бандл в static).

## Решение

A.

## Обоснование

- Задача — скелет без бизнес-логики: A даёт рабочий `GET /` минимумом
  зависимостей (ноль дополнительных starter'ов) и стандартным механизмом Boot.
- B и C несут инфраструктуру под будущий реальный UI, которого в scope нет
  («вне scope: UI-экраны»).
- A легко расширяется: при появлении настоящего UI решение пересматривается
  отдельным ADR, схема модулей (gateway → ui) не меняется.

## Последствия

- `GET /` → 200, `text/html` — `index.html` из process-ui (API-контракт
  design.md §13).
- Плейсхолдер `index.html` обязан содержать строку `process-ui` (анкер для
  IT-проверок тестировщика).
- Ресурсы ui попадают в classpath gateway transitively через compile-зависимость.
- **Поправка (ADR-006/DEC-010):** после перехода gateway на WebFlux механизм
  работает без изменений — статическая отдача в WebFlux (default-локации,
  включая `classpath:/static/`, и welcome-страница `index.html` по `/`)
  обеспечивается auto-configuration WebFlux.
