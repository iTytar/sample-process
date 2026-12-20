# Runbook: TASK-010 (devops, round-03 — диагностика «нет событий шагов 2/3»)

Команды — из корня проекта. Стенд поднимается по процедуре round-01/round-02; ниже — команды
**фактической диагностики** (логи + БД), применённые в round-03.

> Креды Nexus: значение `PASSWORD` в `.env` содержит метасимвол `&` — **НЕ** использовать
> `set -a; . ./.env`.

## 1. Подъём стенда (если снят)

```bash
mkdir -p .data/logs
docker compose up -d
for p in 8080 8081 8082; do
  for i in $(seq 1 30); do
    [ "$(curl -s -o /dev/null -w '%{http_code}' http://localhost:$p/actuator/health)" = "200" ] && break; sleep 2
  done
  echo "$p: $(curl -s -o /dev/null -w '%{http_code}' http://localhost:$p/actuator/health)"
done
docker compose ps   # все healthy
```

## 2. Запуск процесса

```bash
curl -s -X POST http://localhost:8082/api/v1/processes/sampleProcess/start \
     -H 'Content-Type: application/json' -d '{"taskId":"<uuid>"}'
```

## 3. Чтение цепочки из логов движка и модели

```bash
# движок: цепочка «Шаг процесса» + публикация CloudEvent
grep -E 'Шаг процесса \[(STARTED|COMPLETED)\]|Отправка CloudEvent|Запуск процесса' ./.data/logs/process-engine.log | tail -40
# модель: «Применено событие движка» (с taskName) + «Применено событие» (state old→new)
grep -E 'Применено событие движка|Применено событие:' ./.data/logs/process-model.log | tail -40
```

## 4. Чтение БД движка (H2-файл, read-only)

Движок держит файл-лок — сначала **остановить** `process-engine`, затем запросить, затем поднять обратно
(или выполнить в рамках финальной очистки).

```bash
docker stop process-engine
H2JAR=$HOME/.m2/repository/com/h2database/h2/2.5.252/h2-2.5.252.jar
_sql() { java -cp "$H2JAR" org.h2.tools.Shell \
  -url "jdbc:h2:file:$PWD/.data/h2/engine;IFEXISTS=TRUE;ACCESS_MODE_DATA=r" -user SA -password "" -sql "$1"; }

_sql "SELECT ID_,PROC_INST_ID_,NAME_,TASK_DEF_KEY_,ASSIGNEE_,CREATE_TIME_ FROM ACT_RU_TASK"          # активные задачи
_sql "SELECT PROC_INST_ID_,PROC_DEF_KEY_,CAST(END_TIME_ AS VARCHAR) END,COALESCE(DELETE_REASON_,'-') DEL FROM ACT_HI_PROCINST ORDER BY START_TIME_ DESC"  # RUNNING?
_sql "SELECT COUNT(*) CNT FROM ACT_HI_INCIDENT"                                                     # инциденты (ожидаем 0)
_sql "SELECT ID_,PROC_INST_ID_,ACT_ID_,SUSPENSION_STATE_ FROM ACT_RU_EXECUTION"                      # где остановилась ветка
_sql "SELECT ID_,KEY_,VERSION_,DEPLOYMENT_ID_ FROM ACT_RE_PROCDEF ORDER BY VERSION_ DESC"           # активная модель
_sql "SELECT ID_,NAME_,DEPLOY_TIME_ FROM ACT_RE_DEPLOYMENT ORDER BY DEPLOY_TIME_ DESC"              # что задеплоено
```

## 5. Интерпретация (кратко)

- Цепочка «Шаг процесса» дошла до шага 3 (`STARTED` userTask) — события шагов 2/3 есть.
- `ACT_RU_TASK` = «шаг 3», `ACT_HI_PROCINST.END_TIME_` = NULL → **wait-state на userTask**.
- `ACT_HI_INCIDENT` = 0 → ошибок делегата/публикации нет.
- Дубли на «шаг 2» → ручной `camunda:executionListener` во внешне задеплоенной `user-v5-process.bpmn`
  (риск №6 ADR-013, зона developer/architect).

## 6. Очистка окружения

```bash
docker compose down
docker compose ps                                       # пусто
ss -ltnp | grep -E ':(8080|8081|8082|9092)'            # свободны
# .data/ (персистентный том) не удалять — там H2 + файловые логи для анализа.
# target/ и образы оставить для следующих раундов. Секреты из .env не выводить.
```
