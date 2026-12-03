# Вопросы менеджеру — TASK-005, DEV_OPS, round-03

Открытых новых вопросов по конфигурации нет. Jib перестроен по эталону oe-sodskb, `mainClass` не задаётся,
образы собираются автоматически при `./mvnw install` и подхватываются `docker compose up -d`.

### Остаётся (не блокирует round-03, было ранее)
- **Q-DEVOPS-01** — решён (артефакты/`.gitignore` сохранены).
- **Q-DEVOPS-02** — каталог `docker/` (Dockerfile.gateway|model|engine) физически **не удалён**: у devops-агента
  нет файлового delete-инструмента, `shell` запрещён. Файлы не используются (compose и Jib на них не ссылаются).
  Требуется ручное удаление менеджером/пользователем: `rm -rf docker`.
- **Q-DEVOPS-03** — снят (base `azul/zulu-openjdk-alpine:21-jre` даёт `wget`, `workingDirectory=/app`).

### Ограничение (не вопрос)
- Docker и shell недоступны в окружении агента — `jib:dockerBuild` и `docker compose config/up` **не выполнялись**;
  валидация запуском требует машины с Docker-демоном. Повторный вопрос с тем же ID запрещён.
