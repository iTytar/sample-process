# Дефекты — TASK-007, 03-testing, round-02

> Итог повторного тестирования после устранения DEF-001 (цикл REWORK, `DEC-009`,
> коммит `ff5cddf`). Вердикт раунда — **PASS** (все AC подтверждены, открытых
> blocker/major нет).

---

### DEF-001 (blocker) — ЗАКРЫТ, статус **verified**

- Severity: **blocker** (закрыт; в round-01)
- Критерий: **AC-07** (+ в round-01 влечёт неработоспособность AC-02/AC-04/AC-05 end-to-end)
- Ожидаемо: `process-engine` эндпоинты `GET /api/v1/processes` (200) и
  `POST /api/v1/processes` (201) доступны через `process-gateway` (same-origin, без CORS).
- Фактически (round-02): **подтверждено**. GET `/api/v1/processes` через gateway → **200**
  + массив; POST multipart через gateway → **201** + DTO. Специфичный маршрут
  `/api/v1/processes/**` выигрывает у общего `/api/v1/**` → model.
- Причины (по round-01): (1) неверный property-префикс маршрутов в `application.yml`
  (`spring.cloud.gateway.routes` вместо `spring.cloud.gateway.server.webflux.routes`,
  DEC-010) → пустой список маршрутов; (2) отсутствие маршрута `process-engine-processes`
  в боевом `gateway-routes.yml`.
- Устранение (`DEC-009`, коммит `ff5cddf`):
  1. `process-gateway/src/main/resources/application.yml` — префикс изменён на
     `spring.cloud.gateway.server.webflux.routes`; маршрут `process-engine-processes`
     (`order: -1`, `/api/v1/processes/**` → `http://localhost:8082`) объявлен перед
     `process-model-api` (`/api/v1/**` → 8081).
  2. `gateway-routes.yml` (боевой compose) — добавлен маршрут `process-engine-processes`
     (`order: -1`, `/api/v1/processes/**` → `http://process-engine:8082`) перед
     `process-model-api`.
- Шаги воспроизведения (проверка закрытия — live):
  1. `./mvnw -B -pl process-engine,process-gateway -am package -DskipTests`.
  2. `java -jar process-engine/target/process-engine-*.jar` (8082); `java -jar
     process-gateway/target/process-gateway-*.jar` (8080).
  3. `curl http://localhost:8080/api/v1/processes` → **200**.
  4. `curl -F "file=@...test-process.bpmn" http://localhost:8080/api/v1/processes` → **201**.
  5. Контроль: `curl http://localhost:8082/api/v1/processes` → **200**.
- Доказательство (фрагмент вывода round-02, через gateway 8080):
  ```text
  $ curl -s -o /dev/null -w "HTTP %{http_code}\n" http://localhost:8080/api/v1/processes
  HTTP 200
  $ curl -s http://localhost:8080/api/v1/processes
  [{"processKey":"sampleProcess","name":"Sample process (task event audit)","version":1,
    "deploymentTime":"2026-12-03T12:37:19.299Z","deploymentId":"1","resourceName":"bpmn/sample-process.bpmn"}]
  $ curl -s -w "\nHTTP %{http_code}\n" -F "file=@...test-process.bpmn" http://localhost:8080/api/v1/processes
  {"processKey":"itTestProcess",...,"deploymentId":"4",...}
  HTTP 201
  ```
  Проверка сборочного артефакта: в `process-gateway/target/*.jar` (BOOT-INF/classes/application.yml)
  содержится исправленный префикс `spring.cloud.gateway.server.webflux.routes` и
  маршрут `process-engine-processes` (`order: -1`) перед `process-model-api`.
- Статус: **verified** (закрыт, подтверждён live-проверкой AC-07 в round-02).

---

## Наблюдения (не блокируют)

### OBS-001 (minor, информационное) — сохраняется
При выполнении `ProcessLifecycleEventsIT` в логе встречается стектрейс
`kafka.storage.log.ProducerStateManager.writeSnapshot` (IOException при закрытии
файла снапшота) на этапе остановки встроенного брокера (`@EmbeddedKafka`). Тест
проходит (`Tests run: 1, Failures: 0`), сборка зелёная — это шум при teardown
брокера, не влияет на контракт AC. Не является дефектом AC-06; вынесен как
наблюдение. Наблюдалось и в round-01; в round-02 подтверждено повторно.
