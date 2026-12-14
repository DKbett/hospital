-- schema.sql : run this once before starting the program
-- mysql -u root -p < schema.sql

CREATE DATABASE IF NOT EXISTS hospital_db;
USE hospital_db;

-- drop in this order because lab_requests has a foreign key to patients
DROP TABLE IF EXISTS audit_logs;
DROP TABLE IF EXISTS lab_requests;
DROP TABLE IF EXISTS patients;
DROP TABLE IF EXISTS medicine_inventory;

CREATE TABLE patients (
    id INT PRIMARY KEY,
    name VARCHAR(50) NOT NULL,
    heart_rate INT,
    blood_pressure VARCHAR(10),
    temperature DOUBLE,
    update_count INT NOT NULL DEFAULT 0,   -- how many times a nurse updated the vitals
    note_count INT NOT NULL DEFAULT 0,     -- how many notes doctors added
    last_note VARCHAR(100)
);

CREATE TABLE medicine_inventory (
    id INT PRIMARY KEY,
    medicine_name VARCHAR(50) NOT NULL,
    stock INT NOT NULL,
    CHECK (stock >= 0)                     -- database also refuses negative stock
);

CREATE TABLE lab_requests (
    id INT AUTO_INCREMENT PRIMARY KEY,
    patient_id INT NOT NULL,
    test_name VARCHAR(50) NOT NULL,
    requested_by VARCHAR(30),              -- nurse
    processed_by VARCHAR(30),              -- lab technician
    result VARCHAR(50),
    status VARCHAR(15) NOT NULL DEFAULT 'PENDING',   -- PENDING -> COMPLETED -> REVIEWED
    reviewed_by VARCHAR(30),               -- doctor
    FOREIGN KEY (patient_id) REFERENCES patients(id)
);

CREATE TABLE audit_logs (
    id INT AUTO_INCREMENT PRIMARY KEY,
    log_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    actor VARCHAR(30),
    action VARCHAR(30),
    details VARCHAR(100)
);

-- starting stock: 50 doses of one medicine
INSERT INTO medicine_inventory (id, medicine_name, stock) VALUES (1, 'Paracetamol', 50);
