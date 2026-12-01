# Вопросы менеджеру: TASK-002, 02-development, round-02

- Роль: developer
- Дата: 2026-12-01
- Вопросов, блокирующих вердикт, **нет** — реализация завершена,
  `./mvnw -B verify` из корня → BUILD SUCCESS. Ниже — один **неблокирующий**
  вопрос на подтверждение/принятие факта (по §17 дизайна: «при расхождении
  разработчик фиксирует вопрос, не „чинит" молча»).

### Q-DEV-01 (round-02)
- Контекст: design.md §5.2 требует у `TaskState` `@OnDelete(OnDeleteAction.CASCADE)`
  (FK `ON DELETE CASCADE`). В актуальном API на classpath
  (`jakarta.persistence-api 3.2.0` из BOM Boot 4.2.0) аннотаций
  `jakarta.persistence.OnDelete`/`OnDeleteAction` **нет** (проверено
  содержимым jar — в 3.1.0 и 3.2.0 отсутствует); в Hibernate 7.4.15.Final
  имеется Hibernate-аннотация `org.hibernate.annotations.OnDelete` +
  `OnDeleteAction` (элемент аннотации — `action`, `value()` отсутствует).
- Почему блокирует: не блокирует — семантика дизайна (FK `ON DELETE CASCADE`)
  сохранена в полной мере, smoke T-12 подтвердил: в БД `REFERENTIAL_CONSTRAINTS`
  → `DELETE_RULE = CASCADE`; реализация: `@OnDelete(action = OnDeleteAction.CASCADE)`
  из `org.hibernate.annotations`.
- Варианты: A) принять реализацию с `org.hibernate.annotations.OnDelete`
  (статус quo); B) запретить Hibernate-аннотации в пользу чистого JPA —
  тогда CASCADE добивать невозможно средствами JPA-маппинга (нужен
  `@SqlRestrict`/DDL-хук — усложнение без выигрыша).
- Рекомендация: A. Зафиксировать факт в self-check.md/ADR-006-посланиях
  (Hibernate-аннотация — штатный механизм `ON DELETE CASCADE` в Hibernate);
  при необходимости — поправка design.md §5.2 на имя пакета аннотации.
