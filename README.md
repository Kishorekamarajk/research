# SSM Auth

A minimal Spring Boot application for account registration and form-based login.
Accounts are stored in the PostgreSQL `app_user` table. Apply the schema query
before starting the application.

## Requirements

- Java 21
- PostgreSQL

## Configuration

The local defaults use the `postgres` user and a PostgreSQL database named
`auth_db`. Set `DB_PASSWORD` for the local PostgreSQL account. You can also
override the connection details:

- `DB_URL`
- `DB_USERNAME`
- `DB_PASSWORD` (required)
- `SERVER_PORT` (defaults to `8080`)
- `SESSION_COOKIE_SECURE` (set to `true` when serving over HTTPS)

## Run

On Windows, set the database environment variables in PowerShell, then run:

```powershell
.\mvnw.cmd spring-boot:run
```

Open `/register` to create an account, then `/login` to sign in. Passwords are
stored as BCrypt hashes. The application keeps CSRF protection enabled. The
database table query is in `src/main/resources/schema.sql`; run it against the
configured PostgreSQL database before starting the application. Login uses a
single-use image CAPTCHA that expires after five minutes.
