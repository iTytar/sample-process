# Self-check: TASK-007, 02-development, раунд 02 (REWORK, DEF-001)

## Команды

- `./mvnw -B -pl process-gateway verify`

## Результат

- **BUILD SUCCESS** (Total time 51.8 s).
- `Tests run: 2, Failures: 0, Errors: 0, Skipped: 0` (GatewayWebIT — integration run via failsafe).
- Сборка процесс-гейтвея прошла; префикс изменён без влияния на unit/IT-набор поведений.

## Проверка дефекта DEF-001

- [x] В `application.yml` префикс — `spring.cloud.gateway.server.webflux.routes` (не `spring.cloud.gateway.routes`).
- [x] `process-engine-processes` (`order: -1`, `Path=/api/v1/processes/**` → `http://localhost:8082`) объявлен **первым**.
- [x] `process-model-api` (`Path=/api/v1/**` → `http://localhost:8081`) объявлен **после**.
- [x] Порядок/значения соответствуют design §7.1 и ADR-003 (специфичный маршрут первым + явный `order: -1`).
- [x] `server: port 8080`, `management` не изменены.
- [x] Секретов нет; конфиг без хардкод-портов в коде.

## Покрытие / ограничения

- Config-изменение не добавляет новых unit-тестов (чисто декларативная YAML-правка; проверяется сборкой и IT-док WebFlux-гейтвея). Существующие тесты не ослаблялись.
- **Известное ограничение (вне этого раунда):** боевой compose-маршрут `process-engine-processes` (`order: -1`) в корневом `gateway-routes.yml` **не добавлен** — это часть 2 решения DEC-009 и находится в зоне devops. Пока compose-запуск использует `gateway-routes.yml` без специфичного маршрута движка, боевая маршрутизация `/api/v1/processes/**` → engine не гарантирована. Для standalone-запуска (исходный дефект) конфиг исправлен.
- Сборка движка/UI не перезапускалась — по указанию (движок/UI не затрагиваются этим раундом).

## Контекст

- Раунд: 02, причина `DEF-001`. Часть 1 (standalone `application.yml`). Вопросов нет.
