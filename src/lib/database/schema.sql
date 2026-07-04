-- Create Database
CREATE DATABASE IF NOT EXISTS etl_ups_db;
USE etl_ups_db;

-- Users Table
CREATE TABLE IF NOT EXISTS users (
    user_id INT PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL,
    role ENUM('EIC','Coordinator','In-charge','ServiceEngineer','ContractCell') NOT NULL,
    zone VARCHAR(50),
    password VARCHAR(100) NOT NULL
);

-- Assets Table
CREATE TABLE IF NOT EXISTS assets (
    asset_number VARCHAR(50) PRIMARY KEY,
    location VARCHAR(100),
    department VARCHAR(50),
    zone VARCHAR(50),
    ratings VARCHAR(50)
);

-- Complaints Table
CREATE TABLE IF NOT EXISTS complaints (
    complaint_id INT PRIMARY KEY AUTO_INCREMENT,
    asset_number VARCHAR(50),
    raised_by_user_id INT,
    complaint_date DATE,
    category VARCHAR(100),
    description TEXT,
    status ENUM('OPEN','IN_PROGRESS','CLOSED'),
    feedback TEXT,
    closed_by_user_id INT,
    FOREIGN KEY (asset_number) REFERENCES assets(asset_number),
    FOREIGN KEY (raised_by_user_id) REFERENCES users(user_id),
    FOREIGN KEY (closed_by_user_id) REFERENCES users(user_id)
);

-- Insert Sample Users
INSERT INTO users (name, role, zone, password) VALUES
('John Doe', 'EIC', 'All', 'password123'),
('Jane Smith', 'Coordinator', 'BF', 'password123'),
('Bob Johnson', 'In-charge', 'BF', 'password123'),
('Alice Brown', 'ServiceEngineer', 'All', 'password123'),
('Charlie Wilson', 'ContractCell', 'All', 'password123');

-- Insert Sample Assets
INSERT INTO assets (asset_number, location, department, zone, ratings) VALUES
('08091632-33', 'BF-3 PCIR', 'BF', 'BF-3', '2 X 20'),
('08091634-35', 'SP-1 Main', 'SP', 'SP-1', '3 X 30'),
('08091636-37', 'TPP-2 Server', 'TPP', 'TPP-2', '5 X 40');