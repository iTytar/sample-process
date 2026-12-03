# Изменения — TASK-005, DEV_OPS, round-03 (перестройка Jib по эталону oe-sodskb)

## Изменено
- **pom.xml (корень, process-parent)**
  - В `<properties>` добавлены: `<jib-plugin.version>3.4.0</jib-plugin.version>`,
    `<jib.docker.skip>false</jib.docker.skip>`, `<jib.registry.skip>true</jib.registry.skip>`.
  - В `<build>` добавлен `<pluginManagement><plugins>` с `jib-maven-plugin`:
    - `execution docker-build` → `goal dockerBuild` в фазе **install** (`skip=${jib.docker.skip}`);
    - `execution registry-build` → `goal build` в фазе **deploy** (`skip=${jib.registry.skip}`);
    - `configuration`: `<skip>true</skip>`, `from=azul/zulu-openjdk-alpine:21-jre`,
      `to=<groupId>/<artifactId>` + тег `${project.version}`, `container.workingDirectory=/app`,
      `jvmFlags=-Xms256m -Xmx1g`.
  - Файл упорядочен: `<properties>` → `<dependencyManagement>` → `<build><pluginManagement>` + `<build><plugins>`.
- **process-gateway/pom.xml, process-model/pom.xml, process-engine/pom.xml**
  - Инлайн-Jib-конфиг (с `to`/`from`/`container`, `version 3.4.3`) заменён на минимальный:
    ```xml
    <plugin>
      <groupId>com.google.cloud.tools</groupId>
      <artifactId>jib-maven-plugin</artifactId>
      <configuration><skip>false</skip></configuration>
    </plugin>
    ```
  - Версия и полный конфиг наследуются из pluginManagement. `mainClass` НЕ задаётся (Jib берёт
    из манифеста Spring Boot-репакета).

## Декларированы образы Jib (автоматически при install)
- `net.tyt.process/process-gateway:0.0.1-SNAPSHOT`
- `net.tyt.process/process-model:0.0.1-SNAPSHOT`
- `net.tyt.process/process-engine:0.0.1-SNAPSHOT`

## Не изменено
- `docker-compose.yml` — блокировка `image:` уже согласована (`${PROJECT_GROUP:-net.tyt.process}/process-<mod>:${PROJECT_VERSION:-0.0.1-SNAPSHOT}`).
- `.env.example` — `PROJECT_GROUP`/`PROJECT_VERSION` уже заданы.
- `src/main/**`, `process-ui/pom.xml`, существующие `application.yml` — не трогались.
