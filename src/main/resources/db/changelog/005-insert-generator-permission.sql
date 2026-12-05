--liquibase formatted sql

--changeset illya:009-insert-generator-permission
INSERT INTO "ACC_APP_DISPATCHER"."APP_DISPATCHER_PERMISSION" ("ID", "LOGIN", "PASS_BCRYPT", "PERMISSION")
SELECT gen_random_uuid(), 'generate-files', '$2a$10$KfIT7iHynv0RaLFfygqWGuUEsxgJY05oRvADa7AuhnBqO4DlPKBni', 1
    WHERE NOT EXISTS (
        SELECT 1 FROM "ACC_APP_DISPATCHER"."APP_DISPATCHER_PERMISSION" WHERE "LOGIN" = 'generate-files'
    );