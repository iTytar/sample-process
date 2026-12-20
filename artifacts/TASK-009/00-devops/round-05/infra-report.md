# Infra Report: TASK-009, devops, round-05

Роль: devops (финальная сборка на шаге DELIVERY, повторная попытка по новым кредам).
Дата: 2026-12-06 (GMT+7).
Цель: по указанию менеджера использовать вновь созданный пользователем файл `.env` (креды Nexus)
для доступа к внутреннему npm-реестру Nexus (`nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/`),
затем, при подтверждении доступа, полная сборка `./mvnw -B verify` (NFR-01/AC-06/AC-08).

## Источник кред и сохранность `.env` / `.npmrc`

- **Источник кред — корневой `.env` проекта** `/home/region.cbr.ru/69tytaria/projects/github/sample-process/.env`
  (создан пользователем, mtime 2026-12-06 13:08, 52 байта, ASCII). Присутствуют две переменные:
  `USER` и `PASSWORD` (значения в отчёт/коммит не выводились). Проектного `process-ui/frontend/.env` — **нет**.
- **`.env` НЕ изменялся** — только читался (через `set -a; . ./.env`). Креды берутся напрямую из него,
  тестовые npmrc создавались во временном каталоге `/tmp/opencode/` и были удалены.
- **`~/.npmrc` НЕ изменялся** — проверка доступа выполнялась с временным `NPM_CONFIG_USERCONFIG`
  (в `/tmp/opencode/`, удалён). Бэкап `~/.npmrc` из предыдущих раундов сохранён
  (`~/.npmrc.bak-2026-12-06`, вне git, вне артефактов); в этом раунде новый бэкап не создавался и
  правка не потребовалась (доступ не подтверждён).
- **Готовность к сборке на широкой стороне зафиксирована**: `mvnw` присутствует и исполняемый
  (11790 байт, mode 755). `package-lock.json` указывает на внутренний registry
  `https://nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/`.

## Проверка доступа к Nexus — НЕ ПОДТВЕРЖДЕНА (сервер жив, auth нет)

По кредам `USER`/`PASSWORD` из `.env` (basic auth) и в альтернативных формах:

| Проверка | Результат |
|---|---|
| `/service/rest/v1/status` (без auth) | HTTP **200** |
| `bpmn-js` (basic USER:PASSWORD из .env) | HTTP **401** |
| `bpmn-moddle` (basic из .env) | HTTP **401** |
| `camunda-bpmn-js` (basic из .env) | HTTP **401** |
| `diagram-js` (basic из .env) | HTTP **401** |
| `bpmn-js` (PASSWORD как Bearer `_authToken`) | HTTP **401** |
| `bpmn-js` (анонимно) | HTTP **401** |
| `ppod-npm-virtual` `bpmn-js` (basic из .env) | HTTP **401** |
| `search?repository=ppod-npm-trusted&name=bpmn-js` (basic из .env) | HTTP **401** |
| `search?repository=ppod-npm-virtual&name=bpmn-js` (basic из .env) | HTTP **401** |
| `npm ping` (временный npmrc с basic креды из .env) | **E401** `Unable to authenticate, need: BASIC realm="Sonatype Nexus Repository Manager"` |

Заголовок `WWW-Authenticate` на защищённых ресурсах: `BASIC realm="Sonatype Nexus Repository Manager"`.

**Вывод по доступу:** это **не сетевая проблема** (сервер отвечает 200, TCP 443 reachable), а
**недействительные/отозванные креды учётной записи на стороне Nexus** — 401 приходит и с basic
`USER`/`PASSWORD` из `.env`, и с Bearer-интерпретацией пароля, и анонимно на бандлы. Наличие бандлов
`bpmn-js`/`bpmn-moddle`/`camunda-bpmn-js`/`diagram-js` в trusted-репозитории **подтвердить невозможно**
(все запросы к бандлам и к `search` отдают 401).

## Состояние конфигурации

- Креды `USER`/`PASSWORD` из корневого `.env` используются напрямую; конфиг `~/.npmrc` и проектный
  `.npmrc` **не изменялись** (все известные формы кред отклоняются сервером). Смена реестра на публичный
  `registry.npmjs.org` — **запрещена** условием без указания менеджера.
- `~/.npmrc` в этом раунде не правился; временные npmrc удалены.

## Вердикт

**BLOCKED.** Доступ к внутреннему Nexus не подтверждён даже с новыми кредами `USER`/`PASSWORD` из
корневого `.env`: все запросы к бандлам и `search` дают 401, `npm ping` — `E401`. Бандлы bpmn-io
недоступны. Полная сборка `./mvnw -B verify` не запускалась (детерминированно падает на шаге `npm ci`
в `process-ui` с `E401` к внутреннему реестру, как установлено в round-01/02/03) — до восстановления
действительных кред подтвердить BUILD SUCCESS **невозможно**. NFR-01/AC-06/AC-08 остаются открытыми.

## Дополнение (пользователь, TASK-009): `.env` в `.gitignore`

- **Запрос**: не коммитить корневой `.env` (креды Nexus). Секреты из `.env` не читались и не выводились.
- **Изменение**: корневой `.gitignore` — блок «Секреты/локальные креды (TASK-009): не коммитить»:
  `.env`, `.env.*`, `!.env.example` (правило на строке 18).
- **Проверка**: `git check-ignore -v .env` → `.gitignore:18:.env`; `.env.example` не игнорируется;
  `.env` исчез из `git status` (untracked).
- **Остальное окружение без изменений**: креды по-прежнему берутся из `.env`, `~/.npmrc` не изменялся,
  стенд Docker снят (см. очистку round-01).
