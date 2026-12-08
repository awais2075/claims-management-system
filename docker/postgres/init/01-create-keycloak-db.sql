-- Runs only when the postgres volume is first created.
-- Keycloak keeps its own data in a separate database on the same server.
CREATE DATABASE keycloak;
