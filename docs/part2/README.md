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

## Массовое заполнение с Faker

Генератор добавляет 20 000 вымышленных профилей и 100 000 объявлений на русском языке. PostgreSQL создаёт связанные заявки, переписку, передачи, подписки, платежи, аукционы и ставки. Загрузка идёт одной транзакцией с действующими ограничениями и триггерами. Исходные учебные записи из `seed.sql` сохраняются.

Запуск с локальной машины из корня проекта после установки базы и загрузки `seed_faker.sql` на сервер.

```sh
python3 -m venv .venv
.venv/bin/python -m pip install 'Faker==37.12.0'
set -o pipefail
.venv/bin/python docs/part2/database/generate_faker.py |
  ssh -C -p 2222 s468125@helios.cs.ifmo.ru \
    'cd ~/poteryashki-course/docs/part2/database &&
     psql -X -w -h pg -d studs -v schema=s468125 -f -'
```

Число профилей и объявлений можно задать параметрами `--users` и `--listings`. Повторный запуск с тем же именем набора пропускает загрузку. Для нового набора задайте другое имя через `--batch`.

## Демонстрация на helios

Выполните на сервере из каталога проекта.

```sh
cd ~/poteryashki-course
psql -X -w -h pg -d studs -v schema=s468125 -f docs/part2/database/demo.sql
sh docs/part2/database/test_isolated.sh s468125
psql -X -w -h pg -d studs
```

`demo.sql` показывает количество записей в таблицах, триггеры, функции, процедуры и план запроса к каталогу на данных сервера. `test_isolated.sh` подготавливает отдельный набор таблиц для 68 проверок из `test.sql` и откатывает его в конце. Для просмотра определений и проверки защиты введите в `psql` следующие команды.

```text
\d s468125.lf_transfers
\d s468125.lf_auctions
\sf s468125.lf_transfer_guard
\sf s468125.lf_review_complaint
\sf s468125.lf_close_due_auctions
```

На исходном учебном наборе первая команда получит ошибку ограничения `CHECK`, вторая — ошибку триггера «Изменение истории запрещено».

```sql
BEGIN;
UPDATE s468125.lf_tariffs SET duration_days = 0 WHERE id = 1;
ROLLBACK;

BEGIN;
UPDATE s468125.lf_transfers SET finder_confirmed_at = NULL WHERE id = 1;
ROLLBACK;
```

## Сборка PDF

В каталоге `docs/part2` выполните `xelatex -interaction=nonstopmode -halt-on-error report.tex` трижды для оглавления и таблиц. Используются пакеты XeLaTeX и шрифты Times New Roman, Arial и Consolas либо DejaVu Sans Mono. Готовый PDF сохранён рядом с исходниками.
