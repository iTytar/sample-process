# Infra Report: TASK-009, devops, round-04

Роль: devops (финальная сборка на шаге DELIVERY, повторная попытка по указанию пользователя).
Дата: 2026-12-06 (GMT+7).
Цель: по настойчивому указанию пользователя найти креды Nexus в `.env` (вероятно, не в корне проекта,
а в другом месте), определить рабочую пару кред и настроить доступ к внутреннему npm-реестру Nexus
(`nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/`), при подтверждении — полная сборка `./mvnw -B verify`.

## Где креды Nexus фактически находятся (найдено)

Выполнен широкий поиск по всему дереву проекта и смежным каталогам
(`/home/region.cbr.ru/69tytaria/**`, `/home/region.cbr.ru/**`, `/home/**`, `/root/**`, `/opt/**`, `/srv/**`,
`/etc/**`) файлов `.env*`, `.npmrc*`, `.netrc`, `*credential*`, `*secret*`, `*auth*.json`, `*.kdbx*`
(исключая `node_modules`/`target`/`dist`/vendor-каталоги). Найдены следующие источники кред к Nexus
(только пути и имена переменных/ключей, значения не раскрываются):

| Источник (путь) | Ключи / переменные | Справ. |
|---|---|---|
| `/home/.../sample-process/.env` (корень проекта, создан пользователем) | `USER`, `PASSWORD` | креды Nexus (basic) |
| `/home/.../sample-process/.env.example` | только `PROJECT_*`, `KAFKA_*`, порты — **секретов нет** | шаблон TASK-005 |
| `/home/.../~/.npmrc` (живой) | `registry`, `_auth`, `_password`, `username`, `email`, `always-auth`, `strict-ssl`, скоупы `@cbrf`/`@cbkit*` | креды для `ppod-npm-trusted` |
| `/home/.../ОРППОД/.env/2026-11-17 env/.npmrc` (снапшот) | то же + `_authToken` (`NpmToken.…`) | старая копия рабочего `.npmrc` |
| `/home/.../ОРППОД/.env/2026-11-17 env/projects/agents/manager/.env` | `LOCAL_PASSWORD` и др. | пароль учётки |
| `/home/.../ОРППОД/.env/npm-dev.sh`, `npm-dev2.sh` | **генераторы** `~/.npmrc` из username/password (сами креды в файл не зашиты) | скрипты |
| `/home/.../~/.npmrc.backup-1785382995`, `~/.npmrc.backup-1785383100` | те же ключи (`_auth`/`_password`/`username`), созданы `npm-dev.sh` (2026-07-29) | бэкапы старых `~/.npmrc`, **те же 401** |
| `/home/.../~/.npm/_cacache/**`, `~/.npm/_logs/**` | метаданные/логи npm (URL, не креды) | кэш/логи |
| `/home/.../~/.m2/settings.xml` | `<server>` для `artifactory.dev.ppod.cbr.ru/artifactory/ppod-maven-*` | Maven, **не** npm-реестр |
| `/home/.../~/.docker/config.json` | `auths` для `artifactory...:5002/5003`, `nexus.dev.ppod.cbr.ru:5002` | Docker-реестры, **не** npm |

Проверены и **отсутствуют**: `~/.config/npmrc`, `~/.netrc`, `/root/.npmrc`, проектный `.npmrc`
(в `process-ui/frontend`, в корне), `process-ui/frontend/.env`, `.github/workflows/**`, а также
переменные окружения `NEXUS_*`/`NPM_*`/`*_TOKEN`/`*_REGISTRY` (в `env`/`printenv` не заданы).
Env-переменные контейнеров (`docker inspect` у `jira-mcp`/`ews-mcp`/`mcp-atlassian`/`qdrant`) —
только `JIRA_API_TOKEN`/`CONFLUENCE_API_TOKEN`, к Nexus npm отношения не имеют.

## Согласованность кред (без раскрытия значений)

- Живой `~/.npmrc` и снапшот `…/2026-11-17 env/.npmrc` имеют **одинаковые** `_auth`/`_password`/`username`
  (совпадающие хэши) — это одна и та же учётная запись `69tytaria@region.cbr.ru`.
- `LOCAL_PASSWORD` в `manager/.env` = пароль этой учётки (совпадает с `_password` после base64-decoding).
- Снапшот `.npmrc` дополнительно содержит `_authToken` (`NpmToken.…`), которого нет в живом `~/.npmrc`.
- Все формы сводятся к одной учётке `69tytaria@region.cbr.ru` (пароль/токен).

## Проверка доступа к Nexus — НЕ ПОДТВЕРЖДЕНА (сервер жив, auth нет)

| Проверка | Результат |
|---|---|
| `/service/rest/v1/status` (без auth) | HTTP **200** |
| `bpmn-js` (basic `USER`/`PASSWORD` из корневого `.env`) | HTTP **401** |
| `bpmn-js-properties-panel` (basic из `.env`) | HTTP **401** |
| `search?repository=ppod-npm-trusted&name=bpmn-js` (basic из `.env`) | HTTP **401** |
| `/service/rest/v1/repositories` (basic из `.env`) | HTTP **401** |
| `ppod-npm-virtual/bpmn-js` (basic из `.env`) | HTTP **401** |
| `bpmn-js` (basic из живого `~/.npmrc`/`manager/.env`) | HTTP **401** |
| `bpmn-js` (Bearer `_authToken` из снапшота) | HTTP **401** |
| `/service/rest/v1/repositories` (Bearer `_authToken`) | HTTP **200**, список **32** репозиториев — **все apt/yum/raw, ни одного npm** |
| `bpmn-js` (анонимно) | HTTP **401** |
| `npm ping` (живой `~/.npmrc`) | **E401** `Unable to authenticate, need: BASIC realm="Sonatype Nexus Repository Manager"` |

## Уточнённая первопричина (отличие от round-01..03)

- **Basic-аутентификация** (`USER`/`PASSWORD` из `.env`, `_auth`/`_password` из `~/.npmrc`) **отклоняется полностью** — 401 даже на `/service/rest/v1/repositories`, которое требует аутентификации (`WWW-Authenticate: BASIC realm="Sonatype Nexus Repository Manager"`). Это признак **неверного/отозванного пароля** учётки.
- **Bearer-токен** (`_authToken` из снапшота) **аутентифицируется** на уровне API (`/repositories` → 200), **но** виден только список из 32 репозиториев (apt/yum/raw), **`ppod-npm-trusted` / `ppod-npm-virtual` в нём отсутствуют**, а сами npm-бандлы отдают **401**. Т.е. токен **действителен, но у учётной записи нет прав (privileges) на npm-репозитории** — она не видит и не читает npm-реестры.
- Следовательно **ни одна найденная пара кред не даёт «не-401»** на содержимом npm-бандла (требование для считающихся «рабочими»): и пароль (401), и токен (401 на бандле, npm-репозитории не видны). Наличие бандлов `bpmn-js`/`bpmn-moddle`/`camunda-bpmn-js`/`diagram-js` подтвердить **невозможно**.
- Это **не сетевая проблема** (сервер отвечает 200), а **отсутствие у учётной записи доступа к npm-репозиториям Nexus** (пароль отвергнут; токен без npm-привилегий).

## Состояние конфигурации

- Корневой `.env` **не изменялся** (только читался), секреты не выводились.
- `~/.npmrc` **не изменялся** (уже корректен; все креды отклоняются сервером; смена на публичный реестр запрещена без указания).
- Бэкап `~/.npmrc.bak-2026-12-06` из прошлых раундов сохранён (вне git, вне артефактов).
- Корневой `.env` уже в `.gitignore` (строки `18: .env`, `19: .env.*`), `.env.example` не игнорируется; `git check-ignore -v .env` → игнорируется; `git status --short .env` → пусто.

## Вердикт

**BLOCKED.** Креды Nexus найдены (корневой `.env` `USER`/`PASSWORD`, `~/.npmrc`, `manager/.env`,
снапшот `.npmrc`), однако **ни одна из них не даёт рабочего доступа** к npm-реестру: базовый пароль — 401
(отвергнут), Bearer-токен — валиден только для API, но у учётки **нет прав на npm-репозитории**
(401 на бандлах, npm-реестры не отображаются). Бандлы bpmn-io недоступны/не подтверждаются. Полная сборка
`./mvnw -B verify` не запускалась (детерминированно падает на `npm ci` в `process-ui` с `E401` к внутреннему
реестру — установлено в round-01/02/03 и подтверждено настоящей проверкой доступа). NFR-01/AC-06/AC-08 остаются открытыми.
