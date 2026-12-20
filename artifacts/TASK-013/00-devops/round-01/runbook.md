# Runbook: TASK-013, devops round-01 (T-05)

## Что уже готово (в рамках T-05)

- `docker-compose.yml` — сервис `process-model` получает
  `PROCESS_MODEL_ENGINE_BASE_URL: http://process-engine:8082`;
  `docker compose config` — валиден.
- Контейнеры **не поднимались и не перезапускались** (стенд работает на старом
  образе process-model; по указанию менеджера — без перезапусков в этом раунде).

## Как поднимется новый образ process-model (кратко; НЕ выполнялось в этом раунде)

Новый образ с кодом TASK-013 (T-01..T-04) будет собран разработчиком. Подъём:

```bash
# 1. Образ Jib (из корня проекта; остальные модули — без изменений):
./mvnw -pl process-model jib:dockerBuild

# 2. Стенд уже поднят (process-kafka/-engine/-gateway) -> обновить только модель:
docker compose up -d --force-recreate process-model
#    (образ тот же тег 0.0.1-SNAPSHOT; --force-recreate подтянет новую версию тега)

# 3. Готовность (healthcheck compose):
docker compose ps process-model            # healthy
docker logs process-model --tail 50 | grep -i "engine.base-url"   # опц.: строка конфигурации
# либо: curl -s http://localhost:8081/actuator/health
```

Если стенд поднимается целиком (с нуля):

```bash
./mvnw -pl process-model jib:dockerBuild && \
./mvnw -pl process-engine jib:dockerBuild && \
./mvnw -pl process-gateway jib:dockerBuild && \
docker compose up -d
docker compose ps   # все сервисы healthy: kafka -> model/engine -> gateway
```

Проверка на стенде после подъёма (DoD T-05, выполняет тестировщик/менеджер):
клик по кликабельному состоянию задачи → 200, шаг завершён у движка (AC-02/04).

## Остановка (как обычно)

```bash
docker compose down          # контейнеры + сеть process-stack_process-net
# данные сохраняются в .data/ (DEC-001): kafka/, h2/, logs/
```
