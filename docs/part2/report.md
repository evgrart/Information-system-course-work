# ИС «Потеряшки». Этап 2. База данных

Выполнили Шубин Егор Вячеславович и Евграфов Артём Андреевич, группа P3309. Преподаватель Николаев Владимир Вячеславович.

## Модель данных

ER-модель содержит 26 сущностей. Связь между пользователями и ролями M:N представлена в PostgreSQL таблицей `lf_user_roles` с составным первичным ключом `(user_id, role_code)`. В даталогической модели 27 таблиц и 41 внешний ключ. Время хранится в `timestamptz`, суммы в `numeric(12,2)`. Тариф задаёт условия новых заказов, а сохранённый заказ хранит цену и срок, действовавшие при оформлении.

- [ER-модель](model/er_logical.svg)
- [Даталогическая модель](model/er_full.svg)
- [Словарь таблиц и полей](model/dictionary.md)

## 1. Целостность данных

| Правило | Средство PostgreSQL |
| --- | --- |
| Запись относится к существующим пользователю, тарифу, категории или находке | Внешние ключи. Составной FK связывает аукцион с допуском для того же объявления и продавца. [FK аукциона](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/01_tables.sql#L214-L230) |
| Оплата, ставка и интервал содержат допустимые значения | `NOT NULL` и `CHECK` для обязательных полей, конечных положительных сумм, интервалов и статусов. [Поля заказа](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/01_tables.sql#L59-L71) · [Интервал объявления](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/01_tables.sql#L127-L135) |
| Один заказ даёт не более одного периода подписки | `UNIQUE` по заказу и триггер, который проверяет оплату, продолжительность и отсутствие пересечения периодов пользователя. [Ограничение](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/01_tables.sql#L79-L86) · [Триггер подписки](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/02_logic.sql#L111-L127) |
| Карточку утверждает независимый модератор | Триггер проверяет роль, автора решения и допустимость перехода состояния. [Триггер объявления](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/06_use_cases.sql#L1-L28) |
| Личная заявка возможна только на опубликованную находку у автора | Триггер проверяет подписку, тип и статус объявления, автора и хранителя. Частичные уникальные индексы ограничивают активные заявки и резерв. [Функция триггера](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/04_handover.sql#L17-L59) · [Подключение](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/02_logic.sql#L159) · [Уникальные индексы](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/03_indexes.sql#L18-L19) |
| Передача завершается после двух подтверждений или мотивированного решения модератора | `CHECK` на поля передачи. Отложенный триггер проверяет соответствие финального состояния находки связанной заявке и передаче. [Ограничения передачи](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/01_tables.sql#L174-L185) · [Отложенные триггеры](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/02_logic.sql#L160-L185) |
| Закрытая жалоба сохраняет одно решение | Триггер проверяет независимость модератора и запрещает изменение рассмотренной жалобы. `CHECK` требует обоснование. [Триггер жалобы](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/06_use_cases.sql#L64-L84) · [Ограничения жалобы](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/01_tables.sql#L186-L198) |
| Побеждает максимальная допустимая ставка | Триггер проверяет участника, время торгов и шаг. Составной FK привязывает победившую ставку к тому же аукциону. [Проверки торгов](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/02_logic.sql#L322-L352) · [FK победителя](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/01_tables.sql#L240-L241) |

Схема и триггеры находятся в [database](database). SQL-проверки охватывают корректные переходы и прямые записи с нарушением правил. [Протокол](validation/integrity_local.txt).

## 2. Создание, загрузка и удаление

| Скрипт | Назначение |
| --- | --- |
| [create_database.sql](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/create_database.sql#L1-L6) | Создаёт БД `poteryashki_course`, схему `poteryashki` и устанавливает таблицы, триггеры, операции и индексы |
| [seed.sql](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/seed.sql#L7-L71) | В одной транзакции загружает учебные аккаунты, подписки, карточки, заявки, передачи, жалобы и ставки |
| [drop_database.sql](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/drop_database.sql#L1-L3) | Удаляет отдельную учебную БД после подключения к служебной базе `postgres` |
| [create.sql](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/create.sql#L6-L14), [drop.sql](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/drop.sql#L6-L34) | Создают и удаляют объекты проекта в указанной существующей схеме. Удаление проверяет маркер проекта |

Команды для отдельной БД и для готовой схемы приведены в [README](README.md). Локально проверены создание, загрузка, удаление и повторная установка. [Протокол](validation/lifecycle_local.txt).

## 3. PL/pgSQL по шагам первого этапа

| Прецедент и шаг | Вызов | Что фиксирует PostgreSQL |
| --- | --- | --- |
| **UC‑01. Получить доступ**, шаг 4 и A2 | [`lf_consume_token(хеш, назначение)`](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/02_logic.sql#L81-L92) | Один раз принимает действующий токен. Для подтверждения почты сохраняет отметку в профиле |
| **UC‑01**, шаг 10 и A5 | [`lf_activate_subscription(заказ, событие, сумма)`](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/02_logic.sql#L129-L157) | Сверяет оплату с заказом. Начинает период сейчас или после действующего и возвращает его ID. Повтор возвращает ранее созданный период |
| **UC‑02. Опубликовать находку**, шаги 8–9 и A3 | [`lf_review_listing(карточка, модератор, одобрить)`](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/06_use_cases.sql#L30-L48) | Одним обновлением переводит карточку из очереди в `published` или `rejected`, сохраняет автора и время решения, добавляет событие уведомления |
| **UC‑03. Вернуть вещь**, шаги 1–4 и A2 | [`lf_search_listings(…)`](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/05_search.sql#L1-L28), [`lf_open_claim(находка, владелец, приметы)`](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/06_use_cases.sql#L50-L62) | Ищет опубликованные карточки по тексту и фильтрам. Создаёт заявку и закрытый диалог одной операцией. Для находок у организации личная заявка запрещена |
| **UC‑03**, шаги 7–8, 10–13 и A4/A6 | [`lf_reserve_found(заявка, нашедший)`](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/02_logic.sql#L186-L202), [`lf_confirm_transfer(передача, участник)`](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/02_logic.sql#L204-L225) | Оставляет один резерв, возвращает ID передачи. Первое подтверждение оставляет дело открытым, второе закрывает передачу. Подписка нужна при создании заявки и резервировании |
| **UC‑04. Разрешить спор**, шаги 8–10 и A2/A5 | [`lf_resolve_return(передача, модератор, причина)`](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/02_logic.sql#L247-L260), [`CALL lf_review_complaint(жалоба, модератор, решение, причина)`](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/06_use_cases.sql#L86-L107) | Мотивированное завершение передачи выполняется отдельно, когда выдача установлена. Закрытие жалобы сохраняет решение, аудит и уведомление, в том числе когда передача ещё открыта |
| **UC‑05. Продать вещь**, шаги 8–11 и A2/A3/A4/A6 | [`lf_place_bid(лот, покупатель, сумма, ключ)`](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/02_logic.sql#L353-L371), [`CALL lf_close_due_auctions(лимит)`](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/02_logic.sql#L372-L381) | Принимает ставку по актуальной цене. Пакетное завершение определяет победителя и создаёт одну передачу. Лот без ставок закрывается без передачи |

Функции вызываются через `SELECT`, процедуры через `CALL`. Операции действуют в транзакции вызывающего кода. При конкурирующих решениях по объявлению или жалобе условие `state='pending'` оставляет одно решение. Резерв и ставка блокируют запись находки, затем нужные строки заявки или аукциона. [Выбор победителя и создание передачи](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/04_handover.sql#L73-L113).

## 4. Индексы по запросам

| Прецедент | Запрос или правило | Индекс |
| --- | --- | --- |
| UC‑01 | Действующая подписка по пользователю и сроку | B-tree `(user_id, ends_at DESC)`. [DDL](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/03_indexes.sql#L6) |
| UC‑01 | Одна открытая проверка и очередь проверок | Частичные B-tree по `user_id` (уникальный) и `id` для `pending`. [DDL](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/03_indexes.sql#L2-L3) |
| UC‑02 | Карточки автора и очередь модерации | `(author_id,id DESC)` и частичный `(id)` для `pending`. [DDL](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/03_indexes.sql#L10-L11) |
| UC‑03 | Поиск по русскому названию и описанию | GIN по `search_vector` для `published`. [DDL](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/03_indexes.sql#L17) |
| UC‑03 | Фильтры по месту, категории и периоду, следующая страница | B-tree `(location_id,event_at)`, `(kind,category_id,event_at)` и `(id DESC)` для `published`. [DDL](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/03_indexes.sql#L14-L16) |
| UC‑03 | Один резерв, одна открытая заявка от претендента, история диалога | Частичные уникальные индексы по `listing_id` и `(listing_id,claimant_id)`, B-tree по `(conversation_id,id)`. [DDL](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/03_indexes.sql#L18-L21) |
| UC‑04 | Очередь жалоб и наличие открытого спора по находке | Частичные B-tree по `id` и `listing_id` для `pending`. [DDL](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/03_indexes.sql#L25-L27) |
| UC‑05 | Просроченные торги и наибольшая ставка | `(ends_at,id)` для незакрытых торгов с приёмом ставок, `(auction_id,amount DESC,id)` для победителя. [DDL](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/03_indexes.sql#L32-L33) |

Остальные индексы обслуживают запросы, которые сопровождают эти шаги.

- UC‑01. Индекс сеансов по пользователю ограничивает массовый отзыв активными сеансами. Индекс токенов по пользователю, назначению и времени поддерживает лимит повторного письма. Индекс заказов по пользователю и убывающему ID выдаёт историю оплаты от новых к старым.
- UC‑03 и UC‑04. Индекс заявок по находке и статусу ускоряет проверку резерва. Индекс сообщений по отправителю и времени помогает проверить минутный лимит. Индекс жалоб по заявителю и ID обслуживает историю в кабинете.
- UC‑05. Индекс допусков по заявителю и ID обслуживает историю продавца. Уникальный частичный индекс по находке разрешает только один запланированный, активный или приостановленный аукцион.
- Все прецеденты. Индекс уведомлений по пользователю и ID выдаёт последние записи кабинета. Индекс очереди доставки по сроку и ID выбирает события, ожидающие отправки. Отдельный уникальный индекс в миграции передачи исключает повторное событие об истечении одного периода подписки.

Определения сгруппированы по прецедентам в [03_indexes.sql](database/03_indexes.sql). Ограничения `PRIMARY KEY` и `UNIQUE` сами создают индексы. Запрос поиска строит план под переданные фильтры, чтобы условие публикации позволяло использовать частичные индексы. [Документация PostgreSQL о частичных индексах](https://www.postgresql.org/docs/18/indexes-partial.html).

В локальном `EXPLAIN (ANALYZE, BUFFERS)` при 10 000 карточках PostgreSQL выбрал GIN для текста, отдельные B-tree для места, сочетания типа с категорией и курсора. Выборка открытых объявлений и жалоб использовала частичные индексы очередей, а выбор победителя использовал индекс ставок без сортировки. На трёх подписках планировщик выбрал последовательный просмотр. [Запросы для EXPLAIN](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/explain.sql#L36-L74), [полные планы](validation/indexes.txt), [документация PostgreSQL об EXPLAIN](https://www.postgresql.org/docs/18/using-explain.html).

## 5. Результат проверки

В PostgreSQL 18.7 прошли 62 проверки. Они включают отказ при вторичном решении по объявлению или жалобе, запрет заявки на находку у метро, резерв и подтверждения передачи, повтор оплаты, приём ставки и передачу победителю. Выполнены локальный цикл создания и удаления базы и разбор планов по запросам прецедентов. [SQL-проверки UC-02–UC-05](https://github.com/evgrart/Information-system-course-work/blob/02380e9f759e9183148eb774b820b84b06c335b0/docs/part2/database/test.sql#L143-L240) · [PDF отчёта](report.pdf), [протоколы](validation).
