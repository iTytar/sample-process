# Вопросы менеджеру — TASK-005, DEV_OPS, round-02

### Q-DEVOPS-02
- Контекст: по замечанию пользователя каталог `docker/` (Dockerfile.gateway/model/engine) должен быть удалён.
- Почему блокирует: у devops-агента нет инструмента удаления файлов физически (доступны только write/read/create),
  а `shell` (rm/rmdir) запрещён политикой. Файлы Dockerfile остаются в дереве проекта, хотя больше не используются
  (compose не ссылается на них).
- Варианты: A) менеджер/пользователь вручную удаляет `docker/Dockerfile.*` и каталог `docker/`; B) выдать devops-агенту
  доступ к файловому удалению и повторить.  C) оставить файлы (не используются) — не рекомендуется, захламляет проект.
- Рекомендация: A.

### Q-DEVOPS-03 — СНЯТ (решён в round-02 final)
- Было: Jib по умолчанию использует distroless-базовый образ без shell/wget → healthcheck мог не пройти.
- Решено: `<from>azul/zulu-openjdk-alpine:21-jre</from>` (Alpine-JRE содержит busybox-wget) + `container.workingDirectory=/app`.
  База `eclipse-temurin:21-jre` отвергнута, т.к. тоже не содержит wget. Закрывает AC-02/AC-05.
