-- Runs once, when the Postgres data volume is first initialised.
-- Creates the isolated database used by the automated tests (Spring profile "test"),
-- so test runs never touch the development data in chemical_factory_db.
CREATE DATABASE chemical_factory_test;
