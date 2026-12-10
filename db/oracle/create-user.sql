-- Adds a user who can sign in to the Export module. Nothing creates users at start-up: run this once per person,
-- as the owner of the ver_export_ tables, after ver-export-schema.sql. At least one List Manager (MAKER) and one
-- List Owner (APPROVER) are needed: a List Manager builds lists and sends them, a List Owner approves them.
--
-- Replace the four values below. The password is stored as a BCrypt hash, never in clear: see docs/oracle-setup.md,
-- "Generating a password hash" (for example: htpasswd -bnBC 10 "" 'the password' | tr -d ':\n').
--   username      what the person types to sign in, in lower case
--   display_name  the name shown in the sidebar and in the history (for example the person's full name)
--   password_hash the BCrypt hash ($2a$, $2b$ or $2y$, 60 characters)
--   role          MAKER (List Manager) or APPROVER (List Owner)

INSERT INTO ver_export_user (username, display_name, password_hash, role)
VALUES (LOWER('jdupont'), 'Jeanne Dupont', '$2y$10$replace.with.the.bcrypt.hash.of.the.password.............', 'MAKER');

COMMIT;
