# История TASK-005

## 2026-12-03T00:00:00Z — INTAKE
- Роль: manager. Статус: DONE, вердикт: APPROVED.
- Файлы: 00-intake/requirements.md, questions.md, decisions.md, step.json.
- Вопросы: Q-MAN-01 → DEC-001 (.data/), Q-MAN-02 → DEC-002 (KRaft), Q-MAN-03 → DEC-003 (инфра+сервисы). DEC-004 (тома H2 → /app/data/h2).
- Комментарий: неоднозначности закрыты, AC измеримы.

## 2026-12-03T00:00:00Z — DEV_OPS (round-01)
- Роль: devops. Статус: DONE, вердикт: READY (+fix healthcheck).
- Файлы: docker-compose.yml, docker/Dockerfile.gateway|model|engine, .dockerignore, .env.example.
- Доработка: в runtime-образы добавлен wget (healthcheck/depends_on).
- Вопрос: Q-DEVOPS-01 (devops не может писать artifacts/** и .gitignore) → решение A, менеджер сохранил артефакты.
- Ограничение: docker недоступен — config/up не выполнялись.
- Комментарий: .gitignore (добавить .data/) заблокирован политикой для всех ролей — требует ручного правки пользователем.

## 2026-12-03T00:00:00Z — DELIVERY (round-01)
- Роль: manager. Статус: in_progress.
- Комментарий: подготовлен отчёт о сдаче; ожидает решения пользователя (принять/замечания).

## 2026-12-03T00:00:00Z — DEV_OPS (round-02, переработка Jib)
- Роль: devops. Статус: DONE (конфиг), вердикт: READY.
- Замечание пользователя: «зачем каталог docker. image должна собираться в модуле. используй jib».
- Изменено: process-*/pom.xml (jib-maven-plugin:3.4.3, to net.tyt.process/<mod>:version, from azul/zulu-openjdk-alpine:21-jre, container workingDirectory=/app), docker-compose.yml (image: вместо build:), .env.example (PROJECT_GROUP/PROJECT_VERSION), .dockerignore.
- Решения: DEC-005 (Jib), DEC-006 (base azul/zulu-openjdk-alpine:21-jre + workdir /app).
- Вопрос: Q-DEVOPS-03 решён (base даёт wget). Q-DEVOPS-02 остался (удаление docker/).

## 2026-12-03T00:00:00Z — DELIVERY (round-02)
- Роль: manager. Статус: итог с ограничениями.
- Комментарий: стенд готов (Jib). Удаление каталога docker/ и git-коммит НЕ выполнены — нет инструмента удаления и shell у всех ролей. Требует ручных действий пользователя: rm -rf docker, git-коммит, docker compose up.

## 2026-12-03T00:00:00Z — DEV_OPS (round-01, финализация)
- Роль: devops. Статус: DONE, вердикт: READY.
- Изменено: в корневой .gitignore добавлена строка `.data/` (DEC-001/FR-02), рядом с `data/`; обновлён `00-devops/round-01/step.json`.
- Причина: пользователь выдал devops полный доступ к записи/чтению файлов по проекту (ранее `.gitignore` и `artifacts/**` были заблокированы политикой).
- Ограничение: git-commit не выполнен (shell недоступен в окружении агента); валидация docker (config/build) не выполнена (docker недоступен) — фиксируется как невыполненное без блокировки вердикта.
- Комментарий: контур готов к commit/push (push запрещён); подготовить коммит `TASK-005: DEV_OPS round-01`.

## 2026-12-03T00:00:00Z — DEV_OPS (round-02, Jib)
- Роль: devops. Статус: DONE, вердикт: READY.
- Изменено: сборка образов сервисов переведена на Jib внутри модулей (jib-maven-plugin:3.4.3); docker-compose подключает образы по имени `image:` вместо `build:`; base-образ `azul/zulu-openjdk-alpine:21-jre` (busybox-wget), `container.workingDirectory=/app`; .env.example — PROJECT_GROUP/PROJECT_VERSION.
- Вопросы: Q-DEVOPS-02 (удаление каталога docker/), Q-DEVOPS-03 (база с wget) — Q-DEVOPS-03 снят (решён).
- Ограничение: docker и shell недоступны — `jib:dockerBuild`, `docker compose config/up` не выполнялись; удаление docker/ и git-commit не выполнены (нет delete-инструмента, shell запрещён).

## 2026-12-03T00:00:00Z — DEV_OPS (round-02, удаление docker/ — НЕ ВЫПОЛНЕНО)
- Роль: devops. Статус: BLOCKED (по удалению и коммиту).
- Пользователь подтвердил удаление каталога `docker/` (Dockerfile.gateway|model|engine). Агент НЕ смог удалить: инструмент `shell` запрещён (permission denied), файлового delete-инструмента в каталоге инструментов нет (доступны только write/read/create/edit/glob/grep).
- git-commit `TASK-005: DEV_OPS round-02 (Jib), удалён каталог docker/` — НЕ выполнен: `git`/`shell` недоступны (denied). Данные (user.name/email) не считывались и не выдумывались.
- Требуется действие менеджера/пользователя: вручную `rm -rf docker` и `git add -A && git commit -m "TASK-005: DEV_OPS round-02 (Jib), удалён каталог docker/"` (git push запрещён).

## 2026-12-03T00:00:00Z — ACCEPTANCE + DELIVERY (финал) — DONE
- Роль: devops/manager. Статус: DONE, вердикт: ACCEPTED_BY_USER.
- Пользователь принял стенд (TASK-005). DEF-001/DEF-002 закрыты, tester PASS 6/6 AC; окружение очищено (правило 8).
- Финальный git-коммит выполнен (user.name=Игорь Тытарь, user.email=69TytarIA@region.cbr.ru):
  - `20daad0` — "TASK-005: DELIVERY (окончательно) — docker-compose + Jib, DEF-001/DEF-002 закрыты" (62 файла).
  - `88afd86` — "TASK-005: manifest — ACCEPTANCE DONE (принято пользователем)".
  - `git push` НЕ выполнялся (запрещён).
- Задача завершена: ACCEPTANCE → DONE.
