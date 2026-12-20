# Runbook: TASK-009 (devops, round-05)

Сценарии сборки/запуска/проверки зелёного окружения. Команды — из корня проекта.
Обновлено на раунд-05 (2026-12-06): креды взяты из корневого `.env` (`USER`/`PASSWORD`) и проверены —
доступ к Nexus по-прежнему 401.

## Полная сборка (фронтенд + backend)

```bash
./mvnw -B verify        # unit + integration (Java) + npm ci + npm run build (фронт)
```

**Актуальный статус:** шаг `npm ci` в `process-ui` падает с `E401` к реестру
`nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/`. Сервер доступен (200 на `/service/rest/v1/status`),
но **все** формы кред — basic `USER`/`PASSWORD` из корневого `.env`, Bearer-интерпретация пароля,
анонимно — дают **401**. Бандлы bpmn-io подтвердить нельзя. До восстановления действительных кред
полная сборка **не проходит** (см. `infra-report.md`, Q-DEVOPS-03).

## Диагностика доступа к Nexus (без раскрытия секретов)

```bash
# загрузка кред из корневого .env (имена USER/PASSWORD; значения не выводить)
set -a; . ./.env; set +a

# доступность сервера
curl -s -o /dev/null -w '%{http_code}\n' https://nexus.dev.ppod.cbr.ru/service/rest/v1/status -k --max-time 20

# проверка аутентификации к реестру (basic USER:PASSWORD из .env)
curl -s -o /dev/null -w '%{http_code}\n' -u "$USER:$PASSWORD" \
  https://nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/bpmn-js -k --max-time 20

# проверка как Bearer token (альтернативная форма)
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer $PASSWORD" \
  https://nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/bpmn-js -k --max-time 20

# npm ping (креды .env через временный npmrc)
TMPNPM=$(mktemp /tmp/opencode/nexus-env-XXXX.npmrc)
printf 'registry=https://nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/\n//nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/:_auth=%s\nstrict-ssl=false\n' \
  "$(printf '%s:%s' "$USER" "$PASSWORD" | base64)" > "$TMPNPM"
NPM_CONFIG_USERCONFIG="$TMPNPM" npm ping --registry=https://nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/
rm -f "$TMPNPM"
```

Ожидаемое при рабочем доступе: `npm ping` → `PONG`, curl → `200` для `bpmn-js`,
`search` возвращает бандлы. Сейчас: `401` — доступ к реестру не подтверждён.

## Сборка backend-модулей

```bash
./mvnw -B -pl process-engine,process-gateway,process-model -am verify
```

> `process-gateway` зависит от jar `process-ui`, поэтому любой реакторный прогон включает `process-ui`
> и падает на шаге `npm ci` (E401). Изолировать backend без фронтенд-шага нельзя без изменения сборки.

## Сборка образов (Jib) + стенд — без изменений (см. round-01/02)

```bash
./mvnw -pl process-model  jib:dockerBuild
./mvnw -pl process-engine jib:dockerBuild
./mvnw -pl process-gateway jib:dockerBuild
cp .env.example .env        # при необходимости (docker compose читает .env в корне)
docker compose up -d
docker compose config --quiet && echo OK
docker compose ps
```

## Остановка / очистка стенда

```bash
docker compose down
docker compose down -v
```

## Проверка зелёного окружения

```bash
docker compose config --quiet && echo OK
curl -s http://localhost:8080/actuator/health   # gateway
curl -s http://localhost:8082/actuator/health   # engine
curl -s http://localhost:8081/actuator/health   # model
```
