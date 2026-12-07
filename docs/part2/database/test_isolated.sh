#!/bin/sh
set -eu

if [ "$#" -ne 1 ]; then
    echo "Usage: sh test_isolated.sh SCHEMA" >&2
    exit 2
fi
schema=$1
database_dir=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
work=$(mktemp -d /tmp/poteryashki-test.XXXXXX)
trap 'rm -f -- "$work/"*.sql; rmdir -- "$work"' EXIT

# Префикс отделяет таблицы и последовательности каждого запуска от основной базы.
prefix=lfdemo$$
for source in create 01_tables 02_logic 03_indexes 04_handover 05_search \
              06_use_cases 07_integrity verification_guard seed test; do
    sed -e '/^BEGIN;$/d' -e '/^COMMIT;$/d' -e '/^ROLLBACK;$/d' \
        -e "s/lf\\\\_/$prefix\\\\_/g" -e "s/lf_/${prefix}_/g" \
        "$database_dir/$source.sql" > "$work/$source.sql"
done

cat > "$work/run.sql" <<'SQL'
BEGIN;
\ir create.sql
\ir seed.sql
SET CONSTRAINTS ALL IMMEDIATE;
SET CONSTRAINTS ALL DEFERRED;
\ir test.sql
ROLLBACK;
SQL

PGHOST=${PGHOST:-pg} PGDATABASE=${PGDATABASE:-studs} \
    psql -X -w -v ON_ERROR_STOP=1 -v schema="$schema" -f "$work/run.sql"
