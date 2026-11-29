# Дефекты: TASK-001, 03-testing, round-01

- Роль: tester
- Дата: 2026-11-29

**Дефектов не обнаружено.**

Примечания (не дефекты):

1. `@AutoConfigureWebTestClient` отсутствует в Spring Boot 4.2.0 (аннотация
   удалена) — учтено использованием эквивалентного механизма
   (`WebTestClient.bindToServer()` + `@LocalServerPort`), что прямо
   предусмотрено design.md §19.2; контракт §13 не изменён.
2. `tomcat-embed-el:11.0.27` транзитивно присутствует в дереве gateway
   (через `spring-boot-starter-validation` ← Cloud-gateway) — EL-реализация,
   не Tomcat-сервер; зафиксировано в review.md (замечание 2), действия не
   требуется.
3. JDK среды — 25.0.3 при целевом уровне Java 21 (`--release 21`) —
   зафиксировано в review.md (замечание 3), NFR-03 соблюдён.
