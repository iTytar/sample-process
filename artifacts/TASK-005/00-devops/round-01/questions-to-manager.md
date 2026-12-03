### Q-DEVOPS-01
- Контекст: запись в artifacts/00-devops/round-01/** и в .gitignore отклонена политикой permissions (denied: edit). Зона записи devops — только docker-compose.yml, .dockerignore, .env.example, docker/**.
- Почему блокирует: .data/ не в gitignore -> риск коммита данных; артефакты шага не сохранялись.
- Варианты: A) менеджер сохраняет содержимое артефактов и добавляет .data/ в .gitignore; B) выдать devops права на artifacts/** и .gitignore и повторить раунд.
- Рекомендация: A.
- Решение менеджера: A (принято).
```
