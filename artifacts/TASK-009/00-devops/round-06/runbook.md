# Runbook: TASK-009 (devops, round-06)

Команды для локального запуска/проверки зелёного окружения. Все шаги — из корня проекта
`/home/region.cbr.ru/69tytaria/projects/github/sample-process`.

## Окружение

- Java 25.0.3 (LTS), Maven Wrapper 3.9.16, Node v18.20.8 / npm 10.8.2, Docker 25.0.5~astra1 / Compose 2.20.2~astra1.

## Переменные окружения / креды

- Креды Nexus — в корневом `.env` (`USER`, `PASSWORD`) и/или `~/.npmrc`.
- **ВАЖНО (исправление round-06):** значение `PASSWORD` содержит спецсимвол `&`, который является
  метасимволом shell. **НЕ использовать `set -a; . ./.env`** — из-за `&` пароль обрезается/теряется,
  и все запросы дают 401 (ошибка раундов 01–05). Читать `.env` безопасным парсером (без `source`):

  ```bash
  USER=$(awk -F= '/^USER=/{sub(/^[^=]*=/,""); print}' .env)
  PASSWORD=$(awk -F= '/^PASSWORD=/{sub(/^[^=]*=/,""); print}' .env)
  ```

## Шаг A — проверка доступа к Nexus

```bash
BASE=https://nexus.dev.ppod.cbr.ru
# сервер жив
curl -s -o /dev/null -w "%{http_code}\n" "$BASE/service/rest/v1/status"          # ожидаем 200
# бандлы + search (с корректно прочитанными кредами)
curl -s -o /dev/null -w "%{http_code}\n" -u "$USER:$PASSWORD" "$BASE/repository/ppod-npm-trusted/bpmn-js"   # 200
curl -s -o /dev/null -w "%{http_code}\n" -u "$USER:$PASSWORD" "$BASE/repository/ppod-npm-trusted/react"     # 200
curl -s -o /dev/null -w "%{http_code}\n" -u "$USER:$PASSWORD" "$BASE/service/rest/v1/repositories"          # 200
# npm ping
npm ping   # PONG
```

## Шаг B — конфигурация `~/.npmrc` (registry → ppod-npm-trusted)

```bash
PB64=$(printf '%s' "$PASSWORD" | base64 -w0)      # _password
AB64=$(printf '%s:%s' "$USER" "$PASSWORD" | base64 -w0)   # _auth
cat > ~/.npmrc <<EOF
registry=https://nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/
//nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/:_auth=$AB64
//nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/:username=$USER
//nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/:_password=$PB64
always-auth=true
strict-ssl=false
EOF
chmod 600 ~/.npmrc
# бэкап прежнего: cp ~/.npmrc ~/.npmrc.bak-<дата>
```

## Шаг C — сборка фронтенда (npm ci)

```bash
cd process-ui/frontend && npm ci
# ОЖИДАНИЕ: сейчас НЕ проходит — ETARGET: @bpmn-io/properties-panel@>=3.41.2 отсутствует в ppod-npm-trusted.
# До восстановления версии в реестре этот шаг падает. НЕ является ошибкой кода.
```

## Шаг D — полная сборка из корня

```bash
./mvnw -B verify
# ОЖИДАНИЕ: BUILD FAILURE на process-ui (npm-ci, ETARGET по @bpmn-io/properties-panel@>=3.41.2).
# BUILD SUCCESS возможен только после пополнения внутреннего реестра нужной версией
# (или согласованного с менеджером изменения источника для скоупа @bpmn-io).
```

## Примечания

- Публичный регистри `registry.npmjs.org` НЕ использовать без явного указания менеджера (DEC-010).
- Секреты из `.env`/`.npmrc` не коммитить; `.env` уже в `.gitignore`, `~/.npmrc` вне репозитория.
