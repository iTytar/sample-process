# Диагностика падения Kafka — TASK-005, DEV_OPS, round-03 (diagnostics)

Дата: 2026-12-03. Выполнял: devops (полный доступ к docker).
Рабочий каталог: /home/region.cbr.ru/69tytaria/projects/github/sample-process

## 0. Окружение
```
$ docker --version
Docker version 25.0.5~astra1, build 739b53fc

$ docker compose version
Docker Compose version 2.20.2~astra1

$ docker info | head -5
Client:
 Version:    25.0.5~astra1
 Context:    default
 Debug Mode: false
 Pluggins: ...
Server:
 Server Version: 25.0.5~astra1
 Storage Driver: overlay2
 Operating System: Astra Linux
```
Вывод: **доступ к Docker есть** (демон работает, Astra Linux). `getent passwd 1000` → `svc-local-adm` (uid=1000).

## 1. Локальные образы
```
$ docker images | grep -E 'apache/kafka|net.tyt.process'
apache/kafka                       3.9.1            44a48f9d78af   19 months ago   354MB
net.tyt.process/process-gateway    0.0.1-SNAPSHOT   8ddefc04dd79   56 years ago    282MB
net.tyt.process/process-gateway    latest           8ddefc04dd79   56 years ago    282MB
net.tyt.process/process-engine     0.0.1-SNAPSHOT   37a83e5d7428   56 years ago    300MB
net.tyt.process/process-engine     latest           37a83e5d7428   56 years ago    300MB
net.tyt.process/process-model      0.0.1-SNAPSHOT   d77bbcdbd736   56 years ago    289MB
net.tyt.process/process-model      latest           d77bbcdbd736   56 years ago    289MB
```
Все нужные образы присутствуют (kafka 3.9.1 + три сервиса) → шаг 2 (сборка) **не требовался**.

## 3. `docker compose up -d` (первый запуск)
```
 Container process-model  Running
 Container process-kafka  Created
 Container process-kafka  Starting
 Container process-kafka  Started
 Container process-kafka  Waiting
 Container process-kafka  Error
dependency failed to start: container process-kafka exited (1)
rc=1
```

## 4. `docker compose ps`
```
process-kafka   apache/kafka:3.9.1   "/__cacert_entrypoin…"   kafka   6 minutes ago   Exited (1)
process-model   net.tyt.process/process-model:0.0.1-SNAPSHOT  ...     Up 6 minutes (healthy)  0.0.0.0:8081->8081/tcp
process-gateway / process-engine: Created
```
Note: только **kafka** падает; process-model — `Up (healthy)` (Jib-образы работают как root и могут писать в H2).

## 5. Логи kafka (ключевое)
```
process-kafka  | ===> User
process-kafka  | uid=1000(appuser) gid=1000(appuser) groups=1000(appuser)
process-kafka  | ===> Setting default values of environment variables if not already set.
process-kafka  | CLUSTER_ID not set. Setting it to default value: "5L6g3nShT-eMCtK--X86sw"
process-kafka  | ===> Configuring ...
process-kafka  | Running in KRaft mode...
process-kafka  | ===> Launching ...
process-kafka  | ===> Using provided cluster id 5L6g3nShT-eMCtK--X86sw ...
process-kafka  | Formatting metadata directory /data with metadata.version 3.9-IV0. Error while writing meta.properties file /data: java.nio.file.AccessDeniedException: /data/bootstrap.checkpoint.tmp
process-kafka  | ===> User
process-kafka  | uid=1000(appuser) gid=1000(appuser) groups=1000(appuser)
...
```
(Тот же цикл повторяется при каждом перезапуске.)

## 6. Перезапуск kafka
`docker compose up -d kafka` → контейнер стартует, но снова падает с тем же `AccessDeniedException` (полный цикл логов повторяется).

## Диагноз (root cause)
**Kafka не может писать в bind-mount `.data/kafka`** из-за несовпадения владельца каталога на хосте и пользователя в контейнере:
- Контейнер `apache/kafka` запускается от пользователя **`appuser` (uid=1000)**.
- Хост-каталог `./.data/kafka` принадлежит **`root:root` (режим 755)**.
- В результате uid 1000 не может создать/перезаписать `bootstrap.checkpoint.tmp` → `java.nio.file.AccessDeniedException: /data/bootstrap.checkpoint.tmp` (KRaft «Formatting metadata directory»).
- Проверено: `stat` `.data` = root:root 755; `touch .data/kafka/probe` от текущего пользователя — «Отказано в доступе»; uid 1000 = `svc-local-adm` на хосте.

Почему H2 работает, а kafka нет: образы сервисов (Jib | azul/zulu) запускаются от **root** → могут писать в root-owned `.data/h2/*`; `apache/kafka` запускается от **non-root uid 1000** → не может писать в root-owned `.data/kafka`.

## Файловая фактура (собрано)
| Путь | Владелец | Режим | Комментарий |
|---|---|---|---|
| `.data/` | root:root | 755 | нельзя chown/chmod без root |
| `.data/kafka/` | root:root | 755 | блокирует kafka (uid 1000) |
| `.data/h2/` | root:root | 755 | ок для сервисов (root в контейнерах) |

## Предлагаемое решение (НЕ применялось — только диагностика)
Варианты:
- **A (предпочтительно):** сделать `.data/kafka` доступным для uid 1000, например `sudo chown -R 1000:1000 .data/kafka` (или mode 776 / group write). Требует root/sudo — у devops sudo запрещён политикой.
- **B:** перевести тома kafka на **named volume** (docker сам создаёт нужного владельца), либо выставить том так, чтобы владелец :gid совпадал с uid контейнера.
- **C:** запускать контейнер kafka от root (не рекомендуется для продакшена; приемлемо для локального dev-стенда).
- **D:** добавить в compose для kafka `user: "1000:1000"`/настроить каталог — требует правки compose (по заданию — только по явному запросу).

## Что запускал / остановил
- `docker compose up -d` — контур поднят попыточно; kafka падал.
- `docker compose up -d kafka` — перезапускал kafka (падал).
- `docker compose down` — **всё остановлено и удалено**. `docker compose ps -a` пусто. Данные `./.data/` сохранены (bind-mount).
- Правок compose/`src/main/**`/`application.yml` **не делал**.

## Итог
- Доступ к docker: **ДА**. Образы: **все присутствуют** (сборка не потребовалась).
- Причина падения kafka: **`java.nio.file.AccessDeniedException: /data/bootstrap.checkpoint.tmp`** — bind-mount `.data/kafka` root-owned (755), контейнер `apache/kafka` работает от non-root uid 1000, недостаточно прав на запись в `/data`.
- Диагноз согласуется с тем, что kafka — единственный упавший сервис, а Jib-сервисы (root) healthy.
