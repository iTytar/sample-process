# Runbook: TASK-010 (devops, round-01 — диагностика рантайма)

Процедура подъёма стенда с файловым логом, запуска процесса и проверки прохождения/остановки.
Все команды — из корня проекта `/home/region.cbr.ru/69tytaria/projects/github/sample-process`.

> Креды Nexus: значение `PASSWORD` в `.env` содержит метасимвол `&` — **НЕ** использовать `set -a; . ./.env`.
> Для ручной передачи кредов — `USER=$(awk -F= '/^USER=/{sub(/^[^=]*=/,""); print}' .env)` и т.п.

## Шаг 1 — актуализация образов (диагностика требует новых INFO/DEBUG-логов)

```bash
./mvnw -B -pl process-engine,process-model,process-gateway -am install -DskipTests
# ОЖИДАНИЕ: BUILD SUCCESS. Jib пересобирает net.tyt.process/*:0.0.1-SNAPSHOT.
# Тесты отключены (-DskipTests) — для диагностики нужны актуальные jar'ы в образах.
# *Примечание*: полный ./mvnw -B verify (с IT) — зона тестировщика/отдельный шаг.
```

Проверка свежести образов: `docker image inspect net.tyt.process/process-engine:0.0.1-SNAPSHOT --format '{{.Created}}'`
(после пересборки — актуальная дата, не 1970).

## Шаг 2 — включение файлового лога движка

Требование: файловый/полный лог движка, `LOGGING_LEVEL_NET_TYT_PROCESS_ENGINE=DEBUG`.

В `docker-compose.yml` (service `process-engine`) добавлены:
```yaml
environment:
  KAFKA_BOOTSTRAP_SERVERS: ${KAFKA_BOOTSTRAP_SERVERS:-kafka:29092}
  LOGGING_LEVEL_NET_TYT_PROCESS_ENGINE: DEBUG
  LOGGING_FILE_NAME: /app/logs/process-engine.log
volumes:
  - ./.data/h2:/app/data/h2
  - ./.data/logs:/app/logs       # файловый лог движка
```
Проверить, что лог пишется:
```bash
mkdir -p .data/logs
docker compose up -d
docker compose exec process-engine ls -la /app/logs/   # есть process-engine.log
```
Дополнительно собрать консоль движка на хосте (второй источник):
```bash
docker compose logs -f process-engine > /tmp/opencode/task010-engine.log &
```

## Шаг 3 — подъём стенда и ожидание healthy

```bash
docker compose up -d
# дождаться 200 от actuator/health
for i in $(seq 1 30); do
  [ "$(curl -s -o /dev/null -w '%{http_code}' http://localhost:8082/actuator/health)" = "200" ] && break; sleep 2; done
curl -s -o /dev/null -w '%{http_code}\n' http://localhost:8082/actuator/health   # 200
docker compose ps   # все healthy
```

## Шаг 4 — проверка деплоя и запуск процесса

Задеплоенное определение (v5 = реальная правка пользователя, в персистентной H2):
```bash
curl -s http://localhost:8082/api/v1/processes
curl -s http://localhost:8082/api/v1/processes/sampleProcess/bpmn   # структура: шаг1 → шаг2 → userTask «шаг 3»
```
Запуск (проверено оба варианта):
```bash
# с taskId (businessKey)
curl -s -X POST http://localhost:8082/api/v1/processes/sampleProcess/start \
     -H 'Content-Type: application/json' -d '{"taskId":"<uuid>"}'
# без тела (businessKey=null)
curl -s -X POST http://localhost:8082/api/v1/processes/sampleProcess/start
```

## Шаг 5 — сбор фактической цепочки шагов

```bash
grep -E 'Шаг процесса|Авто-завершение|Отправка CloudEvent|PROCESS_COMPLETED|Запуск процесса' /tmp/opencode/task010-engine.log
```
Ожидаемая картина для диагностируемой v5: `[STARTED]`+`[COMPLETED]` только для `sampleTask` («шаг 2»),
далее тишина; `PROCESS_COMPLETED` отсутствует. Исключений/`Incident`/`ERROR` — 0.

Подтверждение wait-state (не incident) — по БД движка (H2). Останавливаем engine, снимаем лок, читаем:
```bash
docker compose stop process-engine
JAR=~/.m2/repository/com/h2database/h2/2.5.252/h2-2.5.252.jar
DB="jdbc:h2:file:$PWD/.data/h2/engine"
java -cp "$JAR" org.h2.tools.Shell -url "$DB" -user sa -password "" \
  -sql "SELECT PROC_INST_ID_,START_TIME_,END_TIME_ FROM ACT_HI_PROCINST WHERE PROC_INST_ID_ IN ('<pi1>','<pi2>');"
# END_TIME_ = null → инстанс активен (wait-state)
java -cp "$JAR" org.h2.tools.Shell -url "$DB" -user sa -password "" \
  -sql "SELECT NAME_,TASK_DEF_KEY_,PROC_INST_ID_ FROM ACT_RU_TASK;"
# → активная задача «шаг 3» (Activity_1qy7frd)
java -cp "$JAR" org.h2.tools.Shell -url "$DB" -user sa -password "" \
  -sql "SELECT COUNT(*) FROM ACT_HI_INCIDENT;"   # 0 → инцидентов нет (не fallback/ошибка)
```

## Очистка окружения

```bash
# остановить фоновый сбор лога (по PID из Шага 2)
docker compose down                                # снять стенд (контейнеры + сеть)
docker compose ps                                  # пусто
ss -ltnp | grep -E ':(8080|8081|8082|9092)'        # свободны
rm -f /tmp/opencode/task010* /tmp/opencode/deployed-v5.bpmn /tmp/opencode/sample-process-user-repro.bpmn
```
- `./.data/` (персистентный том) **не удаляется** — там остаётся пользовательское определение v5
  и диагностические инстансы `1801`/`1809`; их можно каскадно удалить через `DELETE /api/v1/processes/sampleProcess`
  (внимание: удалит все версии) либо точечно из H2 — только по решению менеджера.
- `target/` и собранные образы оставить (нужны для следующих раундов).
- Секреты из `.env` не выводить/не коммитить.

## Примечания

- Порядок в консольном логе может быть «нестройный» между потоками (логи пишутся асинхронно) —
  ориентироваться на `processInstanceId` и timestamps.
- Для достоверного диагноза использована **реальная** задеплоенная v5 из H2, а не реконструкция.
