# Database migrations

Flyway owns the production PostgreSQL schema. Hibernate runs with `ddl-auto=validate` and must not create or update tables.

## Fresh database

Start the application normally. Flyway applies every versioned migration in `src/main/resources/db/migration`. The initial migration creates the complete schema, then Hibernate validates the mappings.

## Existing database created by Hibernate

Back up the database first. Confirm that its tables, columns, types, constraints, and indexes match the schema represented by the current migrations. The application is configured to baseline a non-empty schema at version 1. Flyway records version 1 without running the initial migration. Hibernate then validates entity/table compatibility during startup.

If validation fails, stop deployment and reconcile the existing schema deliberately. Do not change the baseline version merely to suppress the error.

## Adding future migrations

Add a new immutable migration with the next version, for example:

```text
src/main/resources/db/migration/V3__add_child_display_name.sql
```

Migration V2 removes the obsolete `failed_attempts` columns from existing OTP tables. A database baselined at version 1 will apply V2 automatically on its next startup.

Never edit a migration that has already run in a shared environment. Add a new migration instead.

## Integration test

Run the PostgreSQL migration test with Docker available:

```bash
./gradlew test --tests '*FlywayPostgresMigrationTest'
```

The test starts an isolated PostgreSQL container, applies Flyway migrations, boots the Spring application with Hibernate validation enabled, and checks the migration history and core OTP tables. It is skipped automatically when Docker is unavailable.
