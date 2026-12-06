-- KitchenSync menu-service: initieel schema (spec §3.5, Menu-context).
-- MySQL 8.4: UUID = BINARY(16) (Hibernate-mapping), date = DATE.
--
-- menus: één weekmenu per huishouden per week-start (uniek). De recipe_id van
-- menu_items verwijst naar de recipe-context (UBB: menu "kent" recepten niet zelf —
-- details komen via de recipe-client); de FK is bewust NIET een echte foreign key
-- (cross-service, direct-REST-architectuur, geen broker): ontbrekende/verwijderde
-- recepten worden bij rendering overgeslagen (menu blijft leesbaar).
--
-- engine: RULES|LLM (spec §5.1) — welke strategie het menu heeft gegenereerd.

CREATE TABLE menus (
    id           BINARY(16) PRIMARY KEY,
    household_id BINARY(16) NOT NULL,
    week_start   DATE       NOT NULL,
    engine       VARCHAR(16) NOT NULL,
    created_at   DATETIME(6) NOT NULL
);

CREATE UNIQUE INDEX idx_menus_household_week ON menus (household_id, week_start);

CREATE TABLE menu_items (
    id           BINARY(16) PRIMARY KEY,
    menu_id      BINARY(16) NOT NULL,
    day_of_week  INTEGER    NOT NULL,
    recipe_id    BINARY(16) NOT NULL,
    servings     INTEGER    NOT NULL,
    note         VARCHAR(500) NULL,
    CONSTRAINT fk_menu_items_menu FOREIGN KEY (menu_id) REFERENCES menus (id) ON DELETE CASCADE
);

CREATE INDEX idx_menu_items_menu ON menu_items (menu_id);
