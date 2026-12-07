#!/usr/bin/env python3
"""Write a psql import stream with fictional Russian-language coursework data."""

import argparse
import csv
import re
import sys

from faker import Faker


ITEMS = {
    "Аксессуары": ("Зонт", "Перчатки", "Шарф", "Очки", "Кошелёк", "Термос", "Часы"),
    "Электроника": ("Наушники", "Телефон", "Зарядное устройство", "Электронная книга", "Монокуляр"),
    "Документы и банковские карты": ("Пропуск в чехле", "Транспортная карта", "Обложка для документов"),
    "Сумки": ("Рюкзак", "Поясная сумка", "Спортивная сумка", "Сумка для ноутбука"),
}
COLORS = ("чёрный", "серый", "бордовый", "бежевый", "синий", "белый", "зелёный")
FEATURES = (
    "На предмете заметна наклейка.",
    "Есть небольшая царапина с обратной стороны.",
    "Вещь была в тканевом чехле.",
    "На вещи есть светоотражающий элемент.",
    "У вещи есть съёмный ремешок.",
)
LOCATIONS = (
    "Таврический сад", "Удельный парк", "Московский парк Победы", "Юсуповский сад",
    "Московский вокзал", "Витебский вокзал", "Балтийский вокзал", "Финляндский вокзал",
    "площадь Восстания", "Сенная площадь", "площадь Мужества", "Пионерская площадь",
    "Гражданский проспект", "Литейный проспект", "Каменноостровский проспект",
    "набережная реки Фонтанки", "Петроградская набережная", "Малая Садовая улица",
    "Лиговский проспект", "Васильевский остров, 7-я линия", "Невский проспект",
)
LANDMARKS = ("у входа", "у ближайшей остановки", "на пешеходной дорожке", "рядом с переходом")


def listings(rng, count, active_users, location_count):
    for number in range(1, count + 1):
        category = rng.choices(list(ITEMS), weights=(40, 25, 10, 25))[0]
        items = ITEMS[category]
        item = rng.choices(items, weights=(35, 25, 20, 19, 1))[0] if category == "Электроника" else rng.choice(items)
        color = rng.choice(COLORS)
        kind = rng.choices(("found", "lost"), weights=(68, 32))[0]
        state = rng.choices(
            ("published", "archived", "pending", "draft", "rejected"),
            weights=(48, 34, 8, 8, 2),
        )[0]
        time_of_day = rng.choice(("утром", "днём", "после работы", "вечером"))
        detail = rng.choice(FEATURES)
        event = "Находку заметили" if kind == "found" else "Вещь пропала"
        description = f"{event} {time_of_day}. {detail} Место отмечено в объявлении."
        event_age = int((rng.random() ** 2) * 540 * 86400) + 3600
        yield (
            number, rng.randint(1, active_users), rng.randint(1, location_count),
            category, kind, f"{item} · {color}", description, event_age, state,
        )


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--batch", default="faker-v1", help="Unique import name for repeatable loads")
    parser.add_argument("--seed", type=int, default=20261207)
    parser.add_argument("--users", type=int, default=20_000)
    parser.add_argument("--listings", type=int, default=100_000)
    args = parser.parse_args()
    if not re.fullmatch(r"[a-z0-9][a-z0-9-]{0,39}", args.batch):
        parser.error("--batch must be a lowercase identifier of up to 40 characters")
    if args.users < 10 or args.listings < 1:
        parser.error("use at least 10 users and 1 listing")

    fake = Faker("ru_RU")
    fake.seed_instance(args.seed)
    rng = fake.random
    places = [f"{location} — {landmark}" for location in LOCATIONS for landmark in LANDMARKS]
    csv_writer = csv.writer(sys.stdout, lineterminator="\n")

    print(r"\set ON_ERROR_STOP on")
    print(r"\if :{?schema}")
    print(r"\else")
    print(r"\set schema s468125")
    print(r"\endif")
    print(r"\set faker_batch", args.batch)
    print("BEGIN;")
    print('SET LOCAL search_path TO :"schema", pg_catalog;')
    print("SET LOCAL TIME ZONE 'UTC';")
    print("CREATE TEMP TABLE faker_people(n integer PRIMARY KEY, display_name text, member boolean) ON COMMIT DROP;")
    print("CREATE TEMP TABLE faker_places(n integer PRIMARY KEY, description text, id bigint) ON COMMIT DROP;")
    print(
        "CREATE TEMP TABLE faker_listings(n integer PRIMARY KEY, author integer, place integer, category text, "
        "kind text, title text, description text, age integer, state text, id bigint) ON COMMIT DROP;"
    )
    active_users = args.users * 4 // 5
    print(r"\copy faker_people(n,display_name,member) FROM STDIN WITH (FORMAT csv)")
    csv_writer.writerows((n, fake.name(), n <= active_users) for n in range(1, args.users + 1))
    print(r"\.")
    print(r"\copy faker_places(n,description) FROM STDIN WITH (FORMAT csv)")
    csv_writer.writerows(enumerate(places, 1))
    print(r"\.")
    print(r"\copy faker_listings(n,author,place,category,kind,title,description,age,state) FROM STDIN WITH (FORMAT csv)")
    csv_writer.writerows(listings(rng, args.listings, active_users, len(places)))
    print(r"\.")
    print(r"\ir seed_faker.sql")
    print("COMMIT;")


if __name__ == "__main__":
    main()
