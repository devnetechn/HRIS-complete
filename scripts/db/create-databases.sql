-- Creates the HRIS application and test databases with least-privilege logins.
-- Run as a PostgreSQL superuser, passing passwords as psql variables (never stored in this file):
--
--   psql -U postgres -v app_password='...' -v test_password='...' -f scripts/db/create-databases.sql
--
-- The application login owns its schema objects (Flyway runs as it) but is not a superuser,
-- cannot create databases or roles, and cannot bypass row security.

\set ON_ERROR_STOP on

SELECT format('CREATE ROLE hris_app LOGIN PASSWORD %L NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION',
              :'app_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'hris_app') \gexec

SELECT format('CREATE ROLE hris_test LOGIN PASSWORD %L NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION',
              :'test_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'hris_test') \gexec

SELECT 'CREATE DATABASE hris OWNER hris_app ENCODING ''UTF8'' TEMPLATE template0'
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'hris') \gexec

SELECT 'CREATE DATABASE hris_test OWNER hris_test ENCODING ''UTF8'' TEMPLATE template0'
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'hris_test') \gexec

REVOKE ALL ON DATABASE hris FROM PUBLIC;
REVOKE ALL ON DATABASE hris_test FROM PUBLIC;
GRANT CONNECT ON DATABASE hris TO hris_app;
GRANT CONNECT ON DATABASE hris_test TO hris_test;

\connect hris
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
ALTER SCHEMA public OWNER TO hris_app;

\connect hris_test
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
ALTER SCHEMA public OWNER TO hris_test;
