# Этап 2. База данных «Потеряшек»

- [Отчёт PDF](report.pdf) и [текст отчёта](report.md) с привязкой к шагам [UC‑01–UC‑05 первого этапа](../part1/report.md#5-основные-прецеденты).
- [Модели и словарь данных](model) и [SQL-скрипты](database).
- [Результаты проверок](validation). Актуальный локальный прогон приведён в `integrity_local.txt`, `indexes.txt` и `lifecycle_local.txt`.

## Запуск в отдельной локальной БД

Из каталога `docs/part2` выполните команды с ролью PostgreSQL, которой разрешено создавать базы. Параметры подключения задаются обычными переменными `PGHOST`, `PGPORT`, `PGUSER` либо аргументами `psql`.

```sh
psql -X -d postgres -f database/create_database.sql
psql -X -d poteryashki_course -v schema=poteryashki -f database/seed.sql
psql -X -d poteryashki_course -v schema=poteryashki -f database/test.sql
psql -X -d poteryashki_course -v schema=poteryashki -f database/explain.sql
psql -X -d postgres -f database/drop_database.sql
```

Скрипт заполнения рассчитан на свежую схему. Для демонстрации используйте его сразу после создания схемы. `test.sql` и `explain.sql` откатывают тестовые строки. Значения последовательностей PostgreSQL при откате могут продвинуться.

`explain.sql` загружает объёмный учебный набор из `explain_data.sql` и сравнивает каждый из 21 неуникального индекса. Для каждого варианта выполняются три прогрева и 21 замер. Скрипт выводит медианы в миллисекундах и планы, соответствующие медианам. Для своего протокола перенаправьте стандартный вывод `psql` в файл. Запускайте эксперимент в отдельной БД с данными `seed.sql`, поскольку на время замеров он пересоздаёт проверяемые индексы.

В существующей БД с выделенной схемой можно запустить `create.sql`, `seed.sql` и `drop.sql` с `-v schema=ИМЯ_СХЕМЫ`. На helios это база `studs` и схема пользователя. `upgrade_web.sql` обновляет SQL-операции уже установленного проекта.

## Сборка PDF

В каталоге `docs/part2` выполните `xelatex -interaction=nonstopmode -halt-on-error report.tex` трижды для оглавления и таблиц. Используются пакеты XeLaTeX и шрифты Times New Roman, Arial и Consolas либо DejaVu Sans Mono. В Windows можно запустить `build.ps1`. Готовый PDF сохранён рядом с исходниками.
