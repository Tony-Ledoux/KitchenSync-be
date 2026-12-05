-- KitchenSync: databases + app-gebruiker aanmaken voor recipe-service + menu-service
-- (gedraaid door mysql-container bij eerste start)
CREATE DATABASE IF NOT EXISTS recipe_db;
CREATE DATABASE IF NOT EXISTS menu_db;

CREATE USER IF NOT EXISTS 'kitchensync'@'%' IDENTIFIED BY 'devonly-not-for-prod';
GRANT ALL PRIVILEGES ON recipe_db.* TO 'kitchensync'@'%';
GRANT ALL PRIVILEGES ON menu_db.* TO 'kitchensync'@'%';
FLUSH PRIVILEGES;