# Дефекты — TASK-007, 03-testing, round-01

> Зафиксированы по итогам live-проверки AC-07 (поднятые process-engine 8082 +
> process-gateway 8080). Вердикт раунда — **FAIL** (открытый blocker).

---

### DEF-001 (blocker)
- Severity: **blocker**
- Критерий: **AC-07** (+ влечёт неработоспособность **AC-02/AC-04/AC-05** end-to-end)
- Ожидаемо: `process-engine` эндпоинты `GET /api/v1/processes` (200) и
  `POST /api/v1/processes` (201) доступны через `process-gateway` (same-origin, без CORS).
- Фактически: `process-gateway` возвращает **404** на `GET /api/v1/processes` и
  `POST /api/v1/processes` (multipart) — маршрут к движку **не активируется**.
  Напрямую движок (8082) отвечает корректно (200/201), т.е. проблема в конфигурации
  gateway, а не в самом движке.
- Причины (две, обе в конфигурации маршрутов):
  1. **Неверный property-префикс** в
     `process-gateway/src/main/resources/application.yml`: маршруты объявлены под
     `spring.cloud.gateway.routes`, тогда как в Spring Cloud Gateway 2026 / Boot 4.x
     (per `DEC-010`, зафиксировано в корневом `gateway-routes.yml`) актуальный префикс —
     **`spring.cloud.gateway.server.webflux.routes`**. Псевдо-префикс
     `spring.cloud.gateway.routes` даёт **пустой** список маршрутов
     (`gatewayProperties`), поэтому ни один `/api/v1/**`-маршрут не регистрируется —
     все `/api/v1/**` запросы падают в дефолтный 404 gateway. Доказано live-запуском
     (см. «Доказательство»).
  2. **Боевой конфиг `gateway-routes.yml` не обновлён**: в `docker-compose.yml`
     (сервис `process-gateway`) реальная маршрутизация задаётся внешним файлом
     `gateway-routes.yml` через `SPRING_CONFIG_ADDITIONAL_LOCATION` (DEC-010/DEF-002
     TASK-004/005), а в нём по-прежнему только маршрут `process-model-api`
     (`/api/v1/**` → model 8081). Новый маршрут `process-engine-processes`
     (`/api/v1/processes/**` → engine 8082) в этот файл **не добавлен** — даже при
     исправлении префикса в production `/api/v1/processes/**` уходил бы в model (404).
- Шаги воспроизведения:
  1. `./mvnw -B -pl process-engine,process-gateway -am package -DskipTests`.
  2. `java -jar process-engine/target/process-engine-0.0.1-SNAPSHOT.jar` (8082).
  3. `java -jar process-gateway/target/process-gateway-0.0.1-SNAPSHOT.jar` (8080) — без
     переопределения конфига (использует `application.yml`).
  4. `curl http://localhost:8080/api/v1/processes` → **404** (ожидалось 200).
  5. `curl -F "file=@...test-process.bpmn" http://localhost:8080/api/v1/processes`
     → **404** (ожидалось 201).
  6. Контроль: `curl http://localhost:8082/api/v1/processes` → **200** (движок жив).
- Доказательство:

  Контрольный запуск (движок напрямую):
  ```text
  $ curl -s http://localhost:8082/api/v1/processes
  [{"processKey":"sampleProcess",...,"resourceName":"bpmn/sample-process.bpmn"}]
  ```
  Через gateway (application.yml):
  ```text
  $ curl -w "HTTP %{http_code}\n" http://localhost:8080/api/v1/processes
  HTTP 404
  {"timestamp":"...","path":"/api/v1/processes","status":404,"error":"Not Found",...}
  $ curl -w "HTTP %{http_code}\n" -F "file=@...test-process.bpmn" http://localhost:8080/api/v1/processes
  HTTP 404  {"...","path":"/api/v1/processes","status":404,...}
  ```
  Подтверждение первопричины (переопределение конфига на актуальный префикс
  `spring.cloud.gateway.server.webflux.routes` + маршрут на `localhost:8082`):
  ```text
  $ SPRING_CONFIG_ADDITIONAL_LOCATION=/tmp/.../gw-fix-test.yml java -jar process-gateway-*.jar
  $ curl -w "HTTP %{http_code}\n" http://localhost:8080/api/v1/processes
  HTTP 200  [{"processKey":"sampleProcess",...}]
  $ curl -w "HTTP %{http_code}\n" -F "file=@...test-process.bpmn" ...
  HTTP 201  {"processKey":"itTestProcess",...,"deploymentId":"101",...}
  ```
  В `application.yml` (из собранного jar): префикс `spring.cloud.gateway.routes` —
  неверный; в корневом `gateway-routes.yml`: префикс
  `spring.cloud.gateway.server.webflux.routes` (актуальный), но маршрута
  `process-engine-processes`/`/api/v1/processes/**` **нет**.

- Статус: **open**
- Рекомендация (для менеджера → DEV ДОРАБОТКА): (1) исправить префикс в
  `application.yml` на `spring.cloud.gateway.server.webflux.routes` (консистентно с
  DEC-010 и корневым `gateway-routes.yml`) и (2) **добавить** маршрут
  `process-engine-processes` (`order: -1`, `/api/v1/processes/**` → engine) в боевой
  `gateway-routes.yml` **перед** `process-model-api`. Т.к. это зона разработчика и
  конфигурация deployment — правки вне зоны тестировщика; подтверждение — повторный
  IT/rervify + live-сценарий.

---

## Наблюдения (не блокируют)

### OBS-001 (minor, информационное)
При выполнении `ProcessLifecycleEventsIT` в логе встречается стектрейс
`kafka.storage.log.ProducerStateManager.writeSnapshot` (IOException при закрытии
файла снапшота) на этапе остановки встроенного брокера (`@EmbeddedKafka`). Тест
проходит (Tests run: 1, Failures: 0), сборка зелёная — это шум при teardown брокера,
не влияет на контракт AC. Не является дефектом AC-06; вынесен как наблюдение.
