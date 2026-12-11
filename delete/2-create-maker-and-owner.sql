-- TEST SIGN-IN USERS FOR A LOCAL DATABASE. Not for UAT or production (the passwords below are known).
--
--   maker    / Maker@123     List Manager (builds lists, sends them)
--   approver / Approver@123  List Owner (approves lists and delivery endpoints)
--
-- Run ONCE, in SQL Developer, in the "export_app" connection (the owner of the VER_EXPORT_ tables): open this file,
-- pick "export_app" in the connection menu at the top right, press Ctrl+A then F5 (Run Script).
-- The passwords are stored as BCrypt hashes (made with: java -jar export-module-1.0.0-SNAPSHOT.jar hash-password).

INSERT INTO ver_export_user (username, display_name, password_hash, role)
VALUES ('maker', 'List Manager', '$2a$10$LxO6GrT0W.oXIFl3B.HNnO.90bC8yI0ZT.qyLTFJWYG7vMOGvrCYC', 'MAKER');

INSERT INTO ver_export_user (username, display_name, password_hash, role)
VALUES ('approver', 'List Owner', '$2a$10$BkMRx9qBm7SESn2tWsGlj.zRTGX9HBuulwsXVzYQT3IBax4MADLsi', 'APPROVER');

COMMIT;

-- Check: 2 rows.
SELECT username, display_name, role FROM ver_export_user ORDER BY username;
