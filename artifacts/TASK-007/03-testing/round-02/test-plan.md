# Test plan — TASK-007, 03-testing, round-02 (повторное тестирование после устранения DEF-001)

- Роль: tester
- Раунд: 02
- Основание: round-01 вердикт **FAIL** (открытый blocker DEF-001, AC-07).
  Устранение — `DEC-009` (см. `00-intake/decisions.md`): исправлен property-префикс
  маршрутов в `process-gateway/src/main/resources/application.yml`
  (`spring.cloud.gateway.server.webflux.routes`, DEC-010) **и** добавлен маршрут
  `process-engine-processes` (`order: -1`, `/api/v1/processes/**` → engine 8082)
  в боевой `gateway-routes.yml`. Коммит `ff5cddf`.
- Цель: подтвердить, что DEF-001 закрыт (AC-07 → PASS) и оценка других AC не регрессировала.

## Окружение

| Параметр | Значение |
|---|---|
| JDK | 25.0.3 (release 21) |
| Maven | Wrapper `./mvnw` (3.9.x) |
| process-engine | Boot 4.0.4 / Camunda 7.24.0 (standalone-ядро), порт 8082 |
| process-gateway | Boot 4.2.0 / Spring Cloud Gateway WebFlux, порт 8080 |
| БД (тест) | in-memory H2 (test-профиль) |
| БД (live) | файловое H2 `jdbc:h2:file:./data/h2/engine` |

## Матрица AC → тест → тип → что проверяем

| AC | Тест / проверка | Тип | Что проверяем |
|---|---|---|---|
| AC-01 | frontend-контракт + сборка (round-01 подтверждено; UI не изменён в round-02) | contract + build | Меню слева «Задачи/Процессы», активный пункт; раздел задач без регресса; `process-ui` сборка зелёная |
| AC-02 | `GET /api/v1/processes` через gateway (live 8080) + `ProcessesApiIT.listProcesses...` | e2e + integration | 200 + массив `ProcessDefinition` (6 полей) через gateway; контракт полей — IT |
| AC-03 | frontend-контракт + сборка (round-01 подтверждено; UI не изменён) | contract + build | Кнопка «Добавить процесс» → модал с выбором BPMN + опц. имя |
| AC-04 | `POST /api/v1/processes` (multipart) через gateway (live) + `ProcessesApiIT.deployValid...` | e2e + integration | 201 + DTO; новое определение видно в списке (повторный GET через gateway); контракт — IT |
| AC-05 | `POST` с garbage/no-file/invalid-model через gateway (live 400) + `ProcessesApiIT.deploy*400` | e2e + integration | Ошибки 400 («Некорректный BPMN-файл» / «Не указан файл BPMN») возвращаются через gateway; контракт — IT |
| AC-06 | `./mvnw -B verify` (корень) | e2e build | BUILD SUCCESS всех модулей; существующие `*IT` (engine/model/gateway) не регрессируют |
| AC-07 | live: engine(8082) + gateway(8080) → GET/POST `/api/v1/processes` через gateway; контроль напрямую на engine; контроль специфичности маршрута; CORS | e2e | 200 (GET) / 201 (POST) через gateway; движок напрямую — то же; специфичный `/api/v1/processes/**` выигрывает у общего `/api/v1/**`; same-origin без `Access-Control-*` |

## Дополнительно (регресс-round-01)

- `POST /api/v1/processes/{processKey}/start` — `ProcessesApiIT.startProcessNotRegressed` (202/400/404) — не-регресс.
- Повторный деплой идентичного BPMN — `redeployIdenticalBpmnIsIdempotentSuccess` (DEC-005).
- OBS-001 (шумовой стектрейс Kafka при teardown `@EmbeddedKafka`) — проверить, что остался информационным (minor), не блокирует.

## Команды

```bash
./mvnw -B verify                                   # AC-06 + NFR-01
./mvnw -B -pl process-engine,process-gateway -am package -DskipTests   # jar для live AC-07
# live: java -jar process-engine-*.jar (8082); java -jar process-gateway-*.jar (8080)
curl http://localhost:8080/api/v1/processes       # AC-02/AC-07
curl -F "file=@...test-process.bpmn" http://localhost:8080/api/v1/processes   # AC-04/AC-07
curl -F "file=@...garbage.bpmn"    http://localhost:8080/api/v1/processes   # AC-05
curl -F "name=no-file"             http://localhost:8080/api/v1/processes   # AC-05
curl -F "file=@...invalid-model.bpmn" http://localhost:8080/api/v1/processes # AC-05
```
