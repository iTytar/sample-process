# Runbook: TASK-009 (devops, round-04)

Сценарии сборки/запуска/проверки зелёного окружения. Команды — из корня проекта
(`/home/region.cbr.ru/69tytaria/projects/github/sample-process`).

## Проверка состояния окружения

| Компонент | Команда | Версия |
|---|---|---|
| Java (Maven runtime) | `java -version` | 25.0.3 (LTS), Oracle |
| Maven (обёртка) | `./mvnw -v` | 3.9.16 |
| Node.js (хост) | `node -v` | v18.20.8 |
| npm (хост) | `npm -v` | 10.8.2 |
| Node/npm в `process-ui/target` (frontend-maven-plugin) | — | v22.11.0 / npm 10.9.0 |
| Docker Engine / Compose | `docker version`, `docker compose version` | 25.0.5~astra1 / 2.20.2~astra1 |

## Полная сборка (NFR-01 / AC-06 / AC-08)

```bash
cd /home/region.cbr.ru/69tytaria/projects/github/sample-process
./mvnw -B verify
```

> **Текущее состояние: сборка НЕ проходит** — падает на модуле `process-ui` на шаге `npm-ci`
> (`frontend-maven-plugin`) с `E401 Unable to authenticate, need: BASIC realm="Sonatype Nexus Repository Manager"`.
> Причина — отсутствие рабочего доступа к внутреннему npm-реестру `nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/`.
> Это инфраструктурная проблема (см. `infra-report.md` round-01..04, `00-intake/decisions.md` DEC-010),
> а не ошибка Java-кода/тестов.

Пока доступ к npm-реестру не восстановлен, `./mvnw -B verify` **детерминированно падает** — повторный запуск
не требуется (результат известен: BUILD FAILURE на `process-ui`/`npm-ci`).

## Проверка доступа к Nexus (диагностика)

```bash
# 1. Сервер жив?
curl -s -o /dev/null -w '%{http_code}\n' https://nexus.dev.ppod.cbr.ru/service/rest/v1/status   # ожидаем 200

# 2. Доступ к бандлу с кредами из корневого .env (весь раз происходит в скрипте, значения не печатаем)
set -a; . ./.env; set +a
AUTH=$(printf '%s:%s' "$USER" "$PASSWORD" | base64 -w0)
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Basic $AUTH" \
     https://nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/bpmn-js        # 401 => доступа нет
```

Ожидаемый результат при рабочем доступе — **200/206/403-нет-бандла**; при получении **401** доступа нет
(пароль отвергнут или у учётки нет прав на npm-репозитории).

## Проверка npm ping

```bash
npm ping        # должен вернуть PING/PONG без ошибки
```

> В текущем состоянии `npm ping` → `E401 Unable to authenticate, need: BASIC realm="Sonatype Nexus Repository Manager"`.

## Запуск MCP-приложения / стенд

- Docker-стенд `process-stack` (Kafka + сервисы) в рамках TASK-009 снят и очищен (round-01).
- `docker compose config` — валиден (COMPOSE_CONFIG_OK).
- Запущенные инфраструктурные контейнеры (`jira-mcp`, `ews-mcp`, `mcp-atlassian`, `qdrant`) и фоновые
  `java -jar /app/app.jar` — **не относятся к TASK-009** и не изменялись.

## Чистое окружение

- Корневой `.env` (креды Nexus) — **не коммитить** (в `.gitignore`, строки 18–19 `.env`/`.env.*`).
- Креды в отчёты/артефакты/коммиты — **не выводятся** (только имена переменных/ключи).
- Сборка/диагностика не порождает долгоживущих процессов; временные диагностические файлы — вне репозитория.
