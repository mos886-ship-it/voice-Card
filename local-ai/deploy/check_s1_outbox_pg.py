"""Read deployment metadata using the existing application DSN without printing it."""

import os

import psycopg


def main():
    dsn = os.environ.get("DYLAN_TALK_PG")
    if not dsn or os.environ.get("DYLAN_TALK_PG_RELATIONAL") != "1":
        raise SystemExit("Expected the existing relational PostgreSQL app configuration.")
    try:
        with psycopg.connect(dsn, connect_timeout=3) as conn:
            conn.execute("SET TRANSACTION READ ONLY")
            db, schema, role, can_create = conn.execute("""
                SELECT current_database(), current_schema(), current_user,
                       has_schema_privilege(current_schema(), 'CREATE')
            """).fetchone()
            version = conn.execute("SELECT max(version) FROM talk_schema_migrations").fetchone()[0]
    except psycopg.Error:
        raise SystemExit("Could not read the configured relational schema.") from None
    print(f"Database: {db}\nSchema: {schema}\nRole: {role}\nMigration: {version}")
    if version != 2 or not can_create:
        raise SystemExit("Expected migration 2 and CREATE privilege for the app role.")


if __name__ == "__main__":
    main()
