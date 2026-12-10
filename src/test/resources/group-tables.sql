-- Source tables for the tests (Oracle): the groups are discovered from their primary and foreign keys: tg_person
-- (with name, address, address country) and tg_entity (with code).
CREATE TABLE tg_person (person_id NUMBER(10) PRIMARY KEY, birth_year NUMBER(10));
CREATE TABLE tg_person_name (name_id NUMBER(10) PRIMARY KEY, profile_ref NUMBER(10) REFERENCES tg_person (person_id), first_name VARCHAR2(50));
CREATE TABLE tg_person_address (address_no NUMBER(10) PRIMARY KEY, owner_id NUMBER(10) REFERENCES tg_person (person_id), city VARCHAR2(50));
CREATE TABLE tg_address_country (id NUMBER(10) PRIMARY KEY, addr_fk NUMBER(10) REFERENCES tg_person_address (address_no), country VARCHAR2(2));
CREATE TABLE tg_entity (entity_id VARCHAR2(10) PRIMARY KEY, label VARCHAR2(50));
CREATE TABLE tg_entity_code (id NUMBER(10) PRIMARY KEY, ent_ref VARCHAR2(10) REFERENCES tg_entity (entity_id), code VARCHAR2(20));
INSERT INTO tg_person VALUES (1, 1970);
INSERT INTO tg_person VALUES (2, NULL);
INSERT INTO tg_person_name VALUES (1, 1, 'John');
INSERT INTO tg_person_name VALUES (2, 1, 'Johnny');
INSERT INTO tg_person_name VALUES (3, 2, 'Maria');
INSERT INTO tg_person_address VALUES (10, 1, 'London');
INSERT INTO tg_person_address VALUES (11, 1, 'Paris');
INSERT INTO tg_address_country VALUES (1, 10, 'GB');
INSERT INTO tg_address_country VALUES (2, 11, 'FR');
INSERT INTO tg_entity VALUES ('E1', 'ACME');
INSERT INTO tg_entity_code VALUES (1, 'E1', 'ISIN1');
INSERT INTO tg_entity_code VALUES (2, 'E1', 'ISIN2');
