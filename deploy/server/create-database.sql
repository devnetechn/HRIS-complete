-- Creates the production HRIS database and its login, and nothing else (no test database).
-- Run once on the server as the PostgreSQL administrator, in a Command Prompt:
--
--   "C:\Program Files\PostgreSQL\18\bin\psql.exe" -U postgres -f create-database.sql
--
-- psql asks for the new login's password (type it twice); it is not stored in this file
-- or in the command history. Put the same password in C:\HRIS\config\hris.properties as
-- HRIS_DB_PASSWORD.
--
-- The login owns the HRIS tables (database changes run as it at each upgrade) but is not a
-- superuser and cannot create databases or roles.

\set ON_ERROR_STOP on

\prompt 'Password for the new login hris_app: ' app_password
\prompt 'Type it again: ' app_password_again

SELECT :'app_password' = :'app_password_again' AS same \gset
\if :same
\else
    \echo 'The two passwords differ. Nothing was created.'
    \quit
\endif

SELECT length(:'app_password') >= 16 AS long_enough \gset
\if :long_enough
\else
    \echo 'Use at least 16 characters. Nothing was created.'
    \quit
\endif

SELECT format('CREATE ROLE hris_app LOGIN PASSWORD %L NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION',
              :'app_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'hris_app') \gexec

SELECT 'CREATE DATABASE hris OWNER hris_app ENCODING ''UTF8'' TEMPLATE template0'
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'hris') \gexec

REVOKE ALL ON DATABASE hris FROM PUBLIC;
GRANT CONNECT ON DATABASE hris TO hris_app;

\connect hris
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
ALTER SCHEMA public OWNER TO hris_app;

\echo 'Done: database hris, owned by the login hris_app.'
