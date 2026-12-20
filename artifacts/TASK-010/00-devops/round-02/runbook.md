# Runbook: TASK-010 (devops, round-02 — логи process-model INFO+DEBUG+файл)

Процедура подъёма стенда с файловым/полным логом `process-model`, производится после правок round-02.
Все команды — из корня проекта.

> Креды Nexus: значение `PASSWORD` в `.env` содержит метасимвол `&` — **НЕ** использовать `set -a; . ./.env`.

## Шаг 1 — пересборка образов (в лог должен попасть `taskName` из developer round-04)

```bash
./mvnw -B -pl process-model,process-engine,process-gateway -am install -DskipTests
# ОЖИДАНИЕ: BUILD SUCCESS. Jib пересобирает net.tyt.process/*:0.0.1-SNAPSHOT.
```

## Шаг 2 — подъём стенда, ожидание healthy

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

## Шаг 3 — запуск процесса (событие движка -> процесс-модель)

```bash
# с businessKey
curl -s -X POST http://localhost:8082/api/v1/processes/sampleProcess/start \
     -H 'Content-Type: application/json' -d '{"taskId":"<uuid>"}'
```

## Шаг 4 — чтение логов process-model

Два источника, вывод **контрольных строк**:

```bash
# A) файл (персистентный, общий том ./.data/logs)
docker compose exec process-model ls -la /app/logs/            # есть process-model.log
docker compose exec process-model cat /app/logs/process-model.log
# на хосте тоже доступен:
cat ./.data/logs/process-model.log

# B) консоль
docker compose logs -f process-model
```

Фильтр по имени шага/применению события:
```bash
docker compose exec process-model sh -c 'grep -E "Применено событие движка|taskName|Применение события" /app/logs/process-model.log'
# → ожидается INFO-строка с полями taskName, taskStatus, taskDefinitionKey (developer round-04)
```

## Шаг 5 — проверка соответствия выводу движка

Движок логирует шаг (`Шаг процесса [STARTED]/[COMPLETED]`, `PROCESS_COMPLETED`, `Отправка CloudEvent`),
модель — приём/применение события (`Применено событие движка ... taskName=...`). Проверка цепочки:
```bash
grep -E 'Шаг процесса|PROCESS_COMPLETED|Отправка CloudEvent' ./.data/logs/process-engine.log
grep -E 'Применено событие движка|taskName' ./.data/logs/process-model.log
```

## Очистка окружения

```bash
# остановить фоновые сборы лога (docker compose logs -f ... по PID), затем:
docker compose down          # снять стенд
docker compose ps            # пусто
ss -ltnp | grep -E ':(8080|8081|8082|9092)'   # свободны
# .data/ (персистентный том) не удалять — там определения/данные и файловые логи для анализа.
# target/ и образы оставить для следующих раундов. Секреты из .env не выводить.
```
