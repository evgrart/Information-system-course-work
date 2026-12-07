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
| Запись относится к существующим пользователю, тарифу, категории или находке | Внешние ключи. Составной FK связывает аукцион с допуском для того же объявления и продавца. [FK аукциона](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/01_tables.sql#L214-L230) |
| Оплата, ставка и интервал содержат допустимые значения | `NOT NULL` и `CHECK` для обязательных полей, конечных положительных сумм, интервалов и статусов. [Поля заказа](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/01_tables.sql#L59-L71) · [Интервал объявления](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/01_tables.sql#L127-L135) |
| Один заказ даёт не более одного периода подписки | `UNIQUE` по заказу и триггер, который проверяет оплату, продолжительность и отсутствие пересечения периодов пользователя. [Ограничение](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/01_tables.sql#L79-L86) · [Триггер подписки](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L111-L127) |
| Решение по профилю сохраняется при повторной подаче | После отказа участник подаёт новую заявку (UC-01 A3). Триггер запрещает изменять или удалять рассмотренную заявку. [История проверки](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/07_integrity.sql#L1-L5) |
| Карточку утверждает независимый модератор | Триггер проверяет роль, автора решения и допустимость перехода состояния. [Триггер объявления](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/06_use_cases.sql#L1-L28) |
| Личная заявка возможна только на опубликованную находку у автора | Триггер проверяет подписку, тип и статус объявления, автора и хранителя. Частичные уникальные индексы ограничивают активные заявки и резерв. [Функция триггера](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/04_handover.sql#L17-L59) · [Подключение](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L159) · [Уникальные индексы](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/03_indexes.sql#L18-L19) |
| Диалог закреплён за исходной заявкой | Связь с заявкой определяет участников переписки. Триггер запрещает менять эту связь (UC-03, шаги 4–6). [Связь диалога](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/07_integrity.sql#L7-L11) |
| Передача завершается после двух подтверждений или мотивированного решения модератора | `CHECK` на поля передачи. Отложенный триггер проверяет соответствие финального состояния находки связанной заявке и передаче. [Ограничения передачи](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/01_tables.sql#L174-L185) · [Отложенные триггеры](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L160-L185). Триггер сохраняет уже полученную отметку (UC-03 A5). [Защита подтверждения](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/07_integrity.sql#L13-L20) |
| Закрытая жалоба сохраняет одно решение | Триггер проверяет независимость модератора и запрещает изменение рассмотренной жалобы. `CHECK` требует обоснование. [Триггер жалобы](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/06_use_cases.sql#L64-L84) · [Ограничения жалобы](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/01_tables.sql#L186-L198) |
| Побеждает максимальная допустимая ставка | Триггер проверяет участника, время торгов и шаг. Составной FK привязывает победившую ставку к тому же аукциону. [Проверки торгов](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L300-L330) · [FK победителя](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/01_tables.sql#L240-L241) |

Схема и триггеры находятся в [database](database). SQL-проверки охватывают корректные переходы и прямые записи с нарушением правил. [Протокол](validation/integrity_local.txt).

### Обоснование триггеров

В базе установлено 28 триггеров. Триггеры проверки срабатывают и при прямой записи SQL, а отложенные проверки резерва сверяют связанные записи к концу транзакции. Триггеры аудита сохраняют историю действий для разбора спорных ситуаций.

#### Доступ и оплата

| Триггер | Зачем нужен |
| --- | --- |
| [`lf_user_guard`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L50) | Меняет версию токенов при смене пароля или статуса аккаунта. Так ранее выданный токен теряет силу после смены пароля или блокировки. |
| [`lf_verification_guard`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L79) | Проверяет полномочия модератора и исключает проверку собственного профиля. Одобрение допускается после подтверждения почты. |
| [`lf_verification_decision_immutable`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/07_integrity.sql#L2) | Сохраняет принятое решение. После отказа новая проверка оформляется отдельной заявкой, поэтому предыдущий ответ остаётся в истории. |
| [`lf_payment_guard`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L110) | Сверяет сумму и срок нового заказа с действующим тарифом и фиксирует его условия. Это защищает заказ от изменения уже согласованной цены. |
| [`lf_subscription_guard`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L126) | Сверяет период с оплаченным заказом того же пользователя и запрещает пересечение периодов. Доступ выдаётся на оплаченный срок. |
| [`lf_payment_event_immutable`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L25) | Защищает принятые события оплаты от исправления и удаления. По сохранённому событию можно распознать повторное уведомление о платеже. |

#### Объявления, возврат и споры

| Триггер | Зачем нужен |
| --- | --- |
| [`lf_listing_guard`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/06_use_cases.sql#L28) | Проверяет дату находки и полномочия модератора. При допустимой правке опубликованное объявление снова попадает на проверку. |
| [`lf_claim_guard`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L159) | Запрещает заявку на свою находку или на вещь у организации. Проверяет возможность резерва и разрешает создать дело по итогам торгов только для победителя. |
| [`lf_listing_reserved`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L182) | В конце транзакции сверяет статус находки с принятой заявкой, передачей и итогом торгов. Так резерв нельзя сохранить без заявки, а возврат — без закрытой передачи. |
| [`lf_claim_reserved`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L184) | Запускает ту же отложенную проверку при изменении заявки. Например, удаление принятой заявки не оставит находку со статусом «Зарезервировано». |
| [`lf_conversation_claim_immutable`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/07_integrity.sql#L8) | Закрепляет диалог за исходной заявкой. Иначе переписку можно было бы открыть другой стороне, изменив связь. |
| [`lf_message_guard`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L204) | Проверяет право писать в диалоге. Сообщения могут добавлять участники, а служебный доступ появляется при открытой жалобе. |
| [`lf_transfer_guard`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L221) | Требует принятую заявку для создания передачи. Защищает завершённую запись от правок и разрешает служебное решение только независимому модератору. |
| [`lf_transfer_confirmation_immutable`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/07_integrity.sql#L14) | Сохраняет время первого подтверждения каждой стороны. Иначе после стирания отметки передачу можно было бы отменить как неподтверждённую. |
| [`lf_transfer_delete_guard`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L223) | Запрещает удалять записи о передаче, включая очистку всей таблицы. Это сохраняет подтверждения для разбора споров. |
| [`lf_complaint_guard`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/06_use_cases.sql#L83) | Проверяет независимость модератора. После закрытия жалобы защищает решение от повторного рассмотрения и правок. |

#### Аукционы

| Триггер | Зачем нужен |
| --- | --- |
| [`lf_user_block_auctions`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L64) | Приостанавливает торги при блокировке продавца или участника, чья ставка уже принята. Это позволяет разобрать ситуацию до завершения аукциона. |
| [`lf_permission_guard`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L267) | Проверяет, можно ли продавать эту находку. Например, для допуска по сроку проверяет, что после официального заявления прошло шесть месяцев. |
| [`lf_auction_guard`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L308) | Проверяет наличие действующего допуска и защищает условия торгов от подмены. При завершении проверяет срок и соответствие победителя максимальной ставке. |
| [`lf_bid_guard`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L330) | Проверяет допуск покупателя, время и шаг ставки. Запрещает продавцу делать ставки на собственный лот. |
| [`lf_bid_immutable`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L23) | Защищает принятые ставки от исправления и удаления. Это позволяет сверить итог торгов с историей предложений. |

#### Журнал действий

| Триггер | Зачем нужен |
| --- | --- |
| [`lf_audit_immutable`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L21) | Запрещает правку, удаление и очистку журнала. Записи о спорных действиях сохраняются для последующего разбора. |
| [`lf_listing_audit`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L37) | Фиксирует создание и обновление объявления. По журналу можно восстановить последовательность смены статусов при модерации. |
| [`lf_auction_audit`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L38) | Фиксирует изменения аукциона, включая приостановку и закрытие. Это помогает разбирать споры о ходе торгов. |
| [`lf_payment_audit`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L39) | Отмечает создание заказа и смену его статуса. Журнал помогает выяснить, когда в базе зафиксировали оплату. |
| [`lf_permission_audit`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L40) | Фиксирует изменения допуска к продаже. По журналу видно, когда разрешение было выдано или отклонено. |
| [`lf_user_audit`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L41) | Отмечает обновления аккаунта. Это сохраняет историю действий для разбора блокировок и изменений статуса. |
| [`lf_transfer_audit`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L222) | Фиксирует создание и обновления передачи. Журнал помогает выяснить порядок действий при споре о выдаче или получении. |

## 2. Создание, загрузка и удаление

| Скрипт | Назначение |
| --- | --- |
| [create_database.sql](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/create_database.sql#L1-L6) | Создаёт БД `poteryashki_course`, схему `poteryashki` и устанавливает таблицы, триггеры, операции и индексы |
| [seed.sql](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/seed.sql#L7-L71) | В одной транзакции загружает учебные аккаунты, подписки, карточки, заявки, передачи, жалобы и ставки |
| [drop_database.sql](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/drop_database.sql#L1-L3) | Удаляет отдельную учебную БД после подключения к служебной базе `postgres` |
| [create.sql](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/create.sql#L6-L15), [drop.sql](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/drop.sql#L6-L34) | Создают и удаляют объекты проекта в указанной существующей схеме. Удаление проверяет маркер проекта |

Команды для отдельной БД и для готовой схемы приведены в [README](README.md). Локально проверены создание, загрузка, удаление и повторная установка. [Протокол](validation/lifecycle_local.txt).

## 3. PL/pgSQL по шагам первого этапа

| Прецедент и шаг | Вызов | Что делает база данных |
| --- | --- | --- |
| **UC‑01. Получить доступ**, шаг 4 и A2 | [`lf_consume_token(хеш, назначение)`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L81-L92) | Подтверждает адрес почты, если ссылка ещё действует. Каждую ссылку можно использовать один раз. |
| **UC‑01**, шаг 10 и A5 | [`lf_activate_subscription(заказ, событие, сумма)`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L129-L157) | Сверяет сумму с заказом и включает подписку или добавляет дни к действующей. Каждый заказ учитывается один раз. |
| **UC‑02. Опубликовать находку**, шаги 8–9 и A3 | [`lf_review_listing(карточка, модератор, одобрить)`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/06_use_cases.sql#L30-L48) | Сохраняет, кто и когда проверил объявление, и готовит уведомление автору. Одобренное объявление появляется в каталоге. При отказе оно остаётся в кабинете автора. |
| **UC‑03. Вернуть вещь**, шаги 1–4 и A2 | [`lf_search_listings(…)`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/05_search.sql#L1-L28), [`lf_open_claim(находка, владелец, приметы)`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/06_use_cases.sql#L50-L62) | Находит подходящие объявления. Когда участник с подпиской подаёт заявку, открывает переписку с нашедшим. Если вещь передали в организацию, за ней обращаются туда. |
| **UC‑03**, шаги 7–8, 10–13 и A4/A6 | [`lf_reserve_found(заявка, нашедший)`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L186-L202), [`lf_confirm_transfer(передача, участник)`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/07_integrity.sql#L23-L50) | Нашедший с подпиской закрепляет находку за одним получателем. База отмечает возврат, когда нашедший подтвердил выдачу, а получатель подтвердил получение. Она сохраняет время первого подтверждения каждой стороны. |
| **UC‑04. Разрешить спор**, шаги 8–10 и A2/A5 | [`lf_resolve_return(передача, модератор, причина)`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L225-L238), [`CALL lf_review_complaint(жалоба, модератор, решение, причина)`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/06_use_cases.sql#L86-L107) | Сохраняет решение модератора и его причину, уведомляет заявителя. Если модератор установил, что вещь уже выдали, он может отдельно завершить возврат. |
| **UC‑05. Продать вещь**, шаги 8–11 и A2/A3/A4/A6 | [`lf_place_bid(лот, покупатель, сумма, ключ)`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L331-L349), [`CALL lf_close_due_auctions(лимит)`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L350-L359) | Проверяет сумму ставки с учётом текущей цены. Когда торги заканчиваются, выбирает участника с самой высокой ставкой и создаёт запись о передаче для него и продавца. Торги без ставок завершаются без победителя. |

Функции вызываются через `SELECT`, процедуры через `CALL`. Операции действуют в транзакции вызывающего кода. При конкурирующих решениях по объявлению или жалобе условие `state='pending'` оставляет одно решение. Резерв и ставка блокируют запись находки, затем нужные строки заявки или аукциона. [Выбор победителя и создание передачи](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/04_handover.sql#L73-L113).

### Процедуры

#### UC-04. Рассмотрение жалобы

Процедура [`lf_review_complaint`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/06_use_cases.sql#L86-L107) вызывается после решения модератора. Принимает номер открытой жалобы, номер модератора, решение и причину. При значении `true` помечает жалобу как рассмотренную, при `false` — как отклонённую. Вместе с решением база записывает действие в журнал и сохраняет уведомление для заявителя.

#### UC-05. Завершение аукционов по сроку

Процедура [`lf_close_due_auctions`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/02_logic.sql#L350-L359) вызывается фоновым заданием. За один запуск обрабатывает аукционы в пределах заданного лимита от 1 до 1000. По умолчанию лимит равен 100. Выбирает активные и запланированные торги с истёкшим сроком, начиная с тех, чей срок истёк раньше. Для каждого аукциона запускает функцию [`lf_finalize_auction`](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/04_handover.sql#L94-L113). При наличии ставки функция выбирает победителя по наибольшей сумме и создаёт дело для передачи ему вещи. Торги без ставок закрывает без победителя.

## 4. Индексы по запросам

### Условия эксперимента

Замер выполнен локально на PostgreSQL 18.7 (Homebrew) на Apple M1. В тестовой базе 8 103 пользователя, 80 007 объявлений, 98 623 сообщения, 40 501 жалоба и 15 152 ставки. Из объявлений 15 962 опубликованы, из жалоб 501 открыта. Учётные записи, периоды подписки, объявления и история обращений загружались с включёнными ограничениями и триггерами. Размер буферного кеша PostgreSQL составил 128 МиБ.

Для каждого запроса сравнили два варианта на одном наборе данных с одинаковыми параметрами. Сначала оставили все индексы, затем удалили только проверяемый индекс. Другие индексы и настройки планировщика сохранились. Для каждого запроса проверили совпадение результатов и восстановили индекс.

В каждой серии сделали три прогрева и 21 замер. В таблицах указана медиана показателя Execution Time из EXPLAIN (ANALYZE, BUFFERS, TIMING OFF) в миллисекундах. Для отзыва сеансов измеряли только поиск строк для обновления. Временные границы фиксировали заранее. Для лотов к завершению использовали дату через двое суток после заполнения базы. [Загрузка данных](https://github.com/evgrart/Information-system-course-work/blob/213499c09fabfe0fb680f7868975ef4056870bee/docs/part2/database/explain_data.sql#L1-L131) · [Запросы и замеры](https://github.com/evgrart/Information-system-course-work/blob/213499c09fabfe0fb680f7868975ef4056870bee/docs/part2/database/explain.sql#L1-L205) · [Замеры и полные планы](https://github.com/evgrart/Information-system-course-work/blob/213499c09fabfe0fb680f7868975ef4056870bee/docs/part2/validation/indexes.txt) · [Документация EXPLAIN](https://www.postgresql.org/docs/18/sql-explain.html).

### Время выполнения

Ускорение рассчитано как время без индекса, делённое на время с индексом.

#### Доступ и объявления

| Прецедент и запрос | Индекс | С индексом, мс | Без индекса, мс | Ускорение |
| --- | --- | ---: | ---: | ---: |
| UC-01. Сеансы для отзыва | [`lf_refresh_user_idx`](https://github.com/evgrart/Information-system-course-work/blob/213499c09fabfe0fb680f7868975ef4056870bee/docs/part2/database/03_indexes.sql#L3) | 0,004 | 5,727 | 1431,75× |
| UC-01. Повторное письмо | [`lf_verification_token_user_idx`](https://github.com/evgrart/Information-system-course-work/blob/213499c09fabfe0fb680f7868975ef4056870bee/docs/part2/database/03_indexes.sql#L4) | 0,008 | 6,745 | 843,13× |
| UC-01. Действующая подписка | [`lf_subscription_access_idx`](https://github.com/evgrart/Information-system-course-work/blob/213499c09fabfe0fb680f7868975ef4056870bee/docs/part2/database/03_indexes.sql#L5) | 0,007 | 0,012 | 1,71× |
| UC-01. Заказы в кабинете | [`lf_payment_user_idx`](https://github.com/evgrart/Information-system-course-work/blob/213499c09fabfe0fb680f7868975ef4056870bee/docs/part2/database/03_indexes.sql#L6) | 0,029 | 4,039 | 139,28× |
| UC-02. Объявления автора | [`lf_listing_author_idx`](https://github.com/evgrart/Information-system-course-work/blob/213499c09fabfe0fb680f7868975ef4056870bee/docs/part2/database/03_indexes.sql#L9) | 0,008 | 9,253 | 1156,63× |
| UC-02. Очередь модерации | [`lf_listing_moderation_idx`](https://github.com/evgrart/Information-system-course-work/blob/213499c09fabfe0fb680f7868975ef4056870bee/docs/part2/database/03_indexes.sql#L10) | 1,966 | 12,615 | 6,42× |

#### Поиск, возврат и споры

| Прецедент и запрос | Индекс | С индексом, мс | Без индекса, мс | Ускорение |
| --- | --- | ---: | ---: | ---: |
| UC-03. Тип, категория и период | [`lf_listing_search_idx`](https://github.com/evgrart/Information-system-course-work/blob/213499c09fabfe0fb680f7868975ef4056870bee/docs/part2/database/03_indexes.sql#L13) | 0,016 | 0,410 | 25,63× |
| UC-03. Место и период | [`lf_listing_place_idx`](https://github.com/evgrart/Information-system-course-work/blob/213499c09fabfe0fb680f7868975ef4056870bee/docs/part2/database/03_indexes.sql#L14) | 0,017 | 2,113 | 124,29× |
| UC-03. Страница каталога | [`lf_listing_feed_idx`](https://github.com/evgrart/Information-system-course-work/blob/213499c09fabfe0fb680f7868975ef4056870bee/docs/part2/database/03_indexes.sql#L15) | 0,010 | 0,021 | 2,10× |
| UC-03. Поиск слова «термос» | [`lf_listing_text_idx`](https://github.com/evgrart/Information-system-course-work/blob/213499c09fabfe0fb680f7868975ef4056870bee/docs/part2/database/03_indexes.sql#L16) | 0,019 | 2,653 | 139,63× |
| UC-03. Получатель уведомления о возврате | [`lf_claim_listing_idx`](https://github.com/evgrart/Information-system-course-work/blob/213499c09fabfe0fb680f7868975ef4056870bee/docs/part2/database/03_indexes.sql#L19) | 0,004 | 0,281 | 70,25× |
| UC-03. Сообщения диалога | [`lf_message_history_idx`](https://github.com/evgrart/Information-system-course-work/blob/213499c09fabfe0fb680f7868975ef4056870bee/docs/part2/database/03_indexes.sql#L20) | 0,010 | 5,861 | 586,10× |
| UC-03. Лимит сообщений за минуту | [`lf_message_sender_idx`](https://github.com/evgrart/Information-system-course-work/blob/213499c09fabfe0fb680f7868975ef4056870bee/docs/part2/database/03_indexes.sql#L21) | 0,005 | 9,067 | 1813,40× |
| UC-04. Очередь открытых жалоб | [`lf_complaint_queue_idx`](https://github.com/evgrart/Information-system-course-work/blob/213499c09fabfe0fb680f7868975ef4056870bee/docs/part2/database/03_indexes.sql#L24) | 0,065 | 3,984 | 61,29× |
| UC-04. Жалобы пользователя | [`lf_complaint_reporter_idx`](https://github.com/evgrart/Information-system-course-work/blob/213499c09fabfe0fb680f7868975ef4056870bee/docs/part2/database/03_indexes.sql#L25) | 0,005 | 2,223 | 444,60× |
| UC-04. Открытый спор по находке | [`lf_complaint_listing_idx`](https://github.com/evgrart/Information-system-course-work/blob/213499c09fabfe0fb680f7868975ef4056870bee/docs/part2/database/03_indexes.sql#L26) | 0,004 | 0,047 | 11,75× |

#### Торги и уведомления

| Прецедент и запрос | Индекс | С индексом, мс | Без индекса, мс | Ускорение |
| --- | --- | ---: | ---: | ---: |
| UC-05. Допуски продавца | [`lf_permission_applicant_idx`](https://github.com/evgrart/Information-system-course-work/blob/213499c09fabfe0fb680f7868975ef4056870bee/docs/part2/database/03_indexes.sql#L29) | 0,012 | 0,151 | 12,58× |
| UC-05. Торги к завершению | [`lf_auction_due_idx`](https://github.com/evgrart/Information-system-course-work/blob/213499c09fabfe0fb680f7868975ef4056870bee/docs/part2/database/03_indexes.sql#L31) | 0,036 | 0,213 | 5,92× |
| UC-05. Победившая ставка | [`lf_bid_winner_idx`](https://github.com/evgrart/Information-system-course-work/blob/213499c09fabfe0fb680f7868975ef4056870bee/docs/part2/database/03_indexes.sql#L32) | 0,007 | 0,039 | 5,57× |
| UC-01–05. Последние уведомления | [`lf_notification_user_idx`](https://github.com/evgrart/Information-system-course-work/blob/213499c09fabfe0fb680f7868975ef4056870bee/docs/part2/database/03_indexes.sql#L35) | 0,010 | 2,556 | 255,60× |
| UC-01–05. Очередь отправки уведомлений | [`lf_outbox_pending_idx`](https://github.com/evgrart/Information-system-course-work/blob/213499c09fabfe0fb680f7868975ef4056870bee/docs/part2/database/03_indexes.sql#L36) | 0,021 | 0,322 | 15,33× |

### Что показали планы

Медианное время выполнения сократилось для всех проверенных индексов (21 из 21).

- Полнотекстовый поиск. План без проверяемого индекса использовал Index Scan, с индексом — Bitmap Heap Scan + Bitmap Index Scan. Число обращений к блокам — 2 003 без индекса и 24 с ним. Время — 2,653 и 0,019 мс соответственно.
- Очередь жалоб. План без проверяемого индекса использовал Seq Scan, с индексом — Index Scan. Число обращений к блокам — 860 без индекса и 13 с ним. Время — 3,984 и 0,065 мс соответственно.
- Выбор победителя. План без проверяемого индекса использовал Bitmap Heap Scan, с индексом — Index Only Scan. Число обращений к блокам — 6 без индекса и 3 с ним. Время — 0,039 и 0,007 мс соответственно.
- Отдельный индекс очереди проверки профилей удалили по результатам предыдущего замера. Медианы составили 1,366 мс с индексом и 1,364 мс без него. Оба плана обращались к 360 блокам. Для выборки открытых проверок PostgreSQL использует сохранённый частичный уникальный индекс по пользователю. [Предыдущий замер](https://github.com/evgrart/Information-system-course-work/blob/2fdcb530b83ceea3c33ea261df3137728400ae8f/docs/part2/validation/indexes.txt#L39).

Для очереди уведомлений исходное определение (next_attempt_at, id) дало тот же обход по первичному ключу, что и при удалённом индексе. Медианы составили 0,324 и 0,323 мс. Очередь читается по id, поэтому пересобрали частичный индекс по id для событий, ожидающих доставки. При новом определении повторный замер дал 0,021 мс с индексом и 0,322 мс без индекса. [Исходный замер очереди](https://github.com/evgrart/Information-system-course-work/blob/213499c09fabfe0fb680f7868975ef4056870bee/docs/part2/validation/outbox-original.txt).

Четыре частичных уникальных индекса в 03_indexes.sql ограничивают число открытых проверок, заявок, резервов и аукционов. Их назначение — целостность данных. Эти индексы и индексы первичных и уникальных ключей сохранялись в обоих вариантах. [Открытая проверка](https://github.com/evgrart/Information-system-course-work/blob/213499c09fabfe0fb680f7868975ef4056870bee/docs/part2/database/03_indexes.sql#L2) · [Резерв и заявки](https://github.com/evgrart/Information-system-course-work/blob/213499c09fabfe0fb680f7868975ef4056870bee/docs/part2/database/03_indexes.sql#L17-L18) · [Действующие торги](https://github.com/evgrart/Information-system-course-work/blob/213499c09fabfe0fb680f7868975ef4056870bee/docs/part2/database/03_indexes.sql#L30).

## 5. Результат проверки

В PostgreSQL 18.7 прошли 68 проверок на новой базе и после обновления прежней схемы. Среди них защита решения по профилю, запрет переноса диалога и стирания первого подтверждения, повторная подача после отказа и повтор подтверждения с сохранением времени. Выполнены локальный цикл создания и удаления базы и разбор планов по запросам прецедентов. [SQL-проверки UC-01–UC-05](https://github.com/evgrart/Information-system-course-work/blob/8b41996a2a01a82aa765bce36015ed91ac8449f7/docs/part2/database/test.sql#L20-L279) · [PDF отчёта](report.pdf), [протоколы](validation).
