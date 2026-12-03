# Вопросы менеджеру — TASK-007, 03-testing, round-01

> Вопросы задаю только менеджеру (пользователю — нет, по регламенту).

---

### Q-TEST-01
- Контекст: **DEF-001 (blocker, AC-07).** Маршрут gateway `process-engine-processes`
  к движку не активируется: в `process-gateway/src/main/resources/application.yml`
  маршруты объявлены под неверным префиксом `spring.cloud.gateway.routes`, тогда как
  в Spring Cloud Gateway 2026 / Boot 4.x актуальный префикс —
  `spring.cloud.gateway.server.webflux.routes` (зафиксировано в корневом
  `gateway-routes.yml`, DEC-010/DEF-002 TASK-004/005). Из-за этого ни один
  `/api/v1/**`-маршрут не регистрируется (все → дефолтный 404 gateway). Кроме того,
  **боевой конфиг маршрутов `gateway-routes.yml`** (подключается в `docker-compose.yml`
  через `SPRING_CONFIG_ADDITIONAL_LOCATION`) **не содержит** маршрута
  `process-engine-processes` — в production `/api/v1/processes/**` уходит бы в model
  (404), даже если префикс исправить. Дизайн `design.md §7.1` сам указывал неверный
  префикс (`spring.cloud.gateway.routes`), т.е. это расхождение против `DEC-010`.
- Почему блокирует: AC-07 (доступ движка через gateway) не выполнен end-to-end;
  из-за этого неработоспособны AC-02 (список) и AC-04 (деплой) при обращении через
  gateway — ядровая функция TASK-007. Вердикт раунда — FAIL.
- Варианты:
  - **A (рекомендую):** исправить префикс в `application.yml` на
    `spring.cloud.gateway.server.webflux.routes` **и** добавить маршрут
    `process-engine-processes` (`order: -1`, `/api/v1/processes/**` → engine) боевую
    `gateway-routes.yml` **перед** `process-model-api`. Консистентно с DEC-010 и
    существующим боевым конфигом; закрывает и локальный, и production-контур.
  - **B:** оставить только `application.yml` (префикс исправить), а `gateway-routes.yml`
    не трогать — тогда в локальном запуске работает, но в docker-стенде всё ещё 404.
    Не рекомендуется.
  - **C:** обновить только `gateway-routes.yml` (префикс там уже верный), а
    `application.yml` оставить как есть — локальный `java -jar` без доп.конфига
    останется нерабочим. Не рекомендуется.
- Рекомендация: **вариант A** (правки в зонах разработчика/девопса) + повторная
  проверка после доработки.

---

> Дополнительно (отражено в test-report.md): `manifest.json` и `history.md` TASK-007
> не изменялись — это вне зоны записи тестировщика (только `03-testing/**`); при
> сдаче раунда их следует актуализировать менеджеру.
