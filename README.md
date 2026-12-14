# Concurrent Patient Management and Medicine Inventory System

Java console app + MySQL (plain JDBC). Simulates 100 patients, 5 doctors, 10 nurses,
3 lab technicians and 2 pharmacists working at the same time on one shared system.

## Project layout

```
hospital/
  schema.sql          creates hospital_db, the 4 tables, and seeds 50 doses
  README.md
  lib/                put the mysql-connector-j JAR here
  src/                all .java files (flat, no packages)
    Main.java  Patient.java  PatientRepository.java  MedicineInventory.java
    Doctor.java  Nurse.java  LaboratoryTechnician.java  Pharmacist.java
    LabRequest.java  DBHelper.java
```

## Requirements

- JDK 17 or newer (`javac -version`)
- MySQL 8.x running on `localhost:3306`
- MySQL Connector/J (`mysql-connector-j-8.x.x.jar`), download from
  https://dev.mysql.com/downloads/connector/j/ (choose "Platform Independent", unzip, take the `.jar`)

## 1. Load the database

From the `hospital/` folder:

```
mysql -u root -p < schema.sql
```

Check it worked:

```
mysql -u root -p -e "SELECT * FROM hospital_db.medicine_inventory;"
```

You should see `Paracetamol` with `stock = 50`.

## 2. Set the database login

The program uses user `root` and password `password` by default (see the top of `src/DBHelper.java`).
Either edit those two lines, or set environment variables before running:

```
# Linux / macOS
export DB_USER=root
export DB_PASS=your_password

# Windows (cmd)
set DB_USER=root
set DB_PASS=your_password
```

## 3. Put the connector JAR in `lib/`

Copy the downloaded file into `hospital/lib/`, for example `lib/mysql-connector-j-8.4.0.jar`.
The commands below use `lib/*` so the exact version number does not matter.

## 4. Compile and run

Linux / macOS:

```
mkdir -p out
javac -cp "lib/*" -d out src/*.java
java -cp "out:lib/*" Main
```

Windows (cmd), note the `;` instead of `:`:

```
mkdir out
javac -cp "lib/*" -d out src\*.java
java -cp "out;lib/*" Main
```

The program resets the tables itself at the start (clears patients, lab requests and audit logs,
and sets stock back to 50), so you can run it as many times as you like.

## What the concurrency tools are used for

| Tool | Where | Why |
|------|-------|-----|
| `synchronized` | `Patient`, `PatientRepository` | vitals must change together; no lost `updateCount++`; DB write happens under the same patient lock so DB = memory |
| `ReentrantLock` | `MedicineInventory.dispenseMed()` | check stock, reduce it and update the DB as one step so stock never goes below 0 |
| `ExecutorService` | `Main` | one fixed thread pool each for nurses, doctors, lab technicians, pharmacists |
| `BlockingQueue` | `Main`, `Nurse`, `LaboratoryTechnician`, `Doctor` | `labQueue` (nurse -> technician) and `resultsQueue` (technician -> doctor) |
| `Semaphore` | `DBHelper` (4 write slots), `Main`/`LaboratoryTechnician` (2 lab stations) | limit concurrent DB writes and concurrent lab tests |

Lab workflow: Nurse inserts a `PENDING` row and puts the request in `labQueue` -> LabTechnician takes it,
uses a lab station, sets `COMPLETED` -> request goes to `resultsQueue` -> Doctor takes it and sets `REVIEWED`.

Shutdown: nurses finish first, then `Main` sends one "poison pill" per technician, then one per doctor,
so every thread ends and the program exits by itself.

## Checking the results

At the end the program prints a report and `[PASS]` / `[FAIL]` lines, for example:

```
Medicine: memory stock=0, DB stock=0, dispensed (memory)=50, DISPENSE audit rows=50, failed attempts=30
Vitals updates: nurses did 200, patients in memory=200, DB sum=200
=== ALL CHECKS PASSED ===
```

You can also check the tables yourself:

```
SELECT * FROM medicine_inventory;                    -- stock should be 0 (80 attempts, only 50 doses)
SELECT COUNT(*) FROM patients;                       -- 100
SELECT status, COUNT(*) FROM lab_requests GROUP BY status;   -- 50 REVIEWED
SELECT action, COUNT(*) FROM audit_logs GROUP BY action;     -- DISPENSE 50, DISPENSE_FAILED 30
SELECT SUM(update_count), SUM(note_count) FROM patients;     -- 200 and 50
```

## Troubleshooting

- `No suitable driver found`: the connector JAR is not in `lib/` or the classpath is wrong.
- `Access denied for user`: fix `DB_USER` / `DB_PASS`.
- `Unknown database 'hospital_db'`: you have not run `schema.sql` yet.
- `Communications link failure`: MySQL is not running or not on port 3306.
