# IT-ресурсы (зона тестировщика)

Дополнительные конфигурационные файлы для интеграционных тестов не
понадобились: файловый H2 во временном каталоге (`@TempDir`) и параметры
запуска передаются программно — `@DynamicPropertySource` в `TaskApiIT`
и аргументы `SpringApplication.run` в `PersistenceIT`
(design.md §14.2, DEC-007).

Файлы БД IT (`it/tasks.mv.db`, `it/persist.mv.db`) создаются в `@TempDir`
на время запуска `mvn verify` и не являются частью исходного кода.
