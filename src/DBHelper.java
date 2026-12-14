import java.sql.*;
import java.util.concurrent.Semaphore;

// All the JDBC code is in this one class so the other classes stay simple.
public class DBHelper {
    // change these if your MySQL setup is different (or set DB_USER / DB_PASS env variables)
    private static final String URL = "jdbc:mysql://localhost:3306/hospital_db?useSSL=false&allowPublicKeyRetrieval=true";
    private static final String USER = System.getenv("DB_USER") != null ? System.getenv("DB_USER") : "root";
    private static final String PASS = System.getenv("DB_PASS") != null ? System.getenv("DB_PASS") : "password";

    // Semaphore: only 4 threads may write to the database at the same time.
    // There are 20 worker threads but MySQL should not get 20 writes at once,
    // so the others wait here for a free "write slot".
    private static final Semaphore dbWriteSlots = new Semaphore(4, true);

    public static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(URL, USER, PASS);
    }

    // take a write slot, returns false if the thread was interrupted while waiting
    private static boolean getSlot() {
        try {
            dbWriteSlots.acquire();
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static void releaseSlot() {
        dbWriteSlots.release();
    }

    // ---------- setup (runs before the threads start, so no semaphore needed) ----------

    public static void resetTables() {
        try (Connection conn = getConnection(); Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("DELETE FROM audit_logs");
            stmt.executeUpdate("DELETE FROM lab_requests");
            stmt.executeUpdate("DELETE FROM patients");
            stmt.executeUpdate("UPDATE medicine_inventory SET stock = 50 WHERE id = 1");
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public static void insertPatient(Patient p) {
        String sql = "INSERT INTO patients (id, name, heart_rate, blood_pressure, temperature, update_count, note_count, last_note) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
        try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setInt(1, p.getId());
            pstmt.setString(2, p.getName());
            pstmt.setInt(3, p.getHeartRate());
            pstmt.setString(4, p.getBloodPressure());
            pstmt.setDouble(5, p.getTemperature());
            pstmt.setInt(6, p.getUpdateCount());
            pstmt.setInt(7, p.getNoteCount());
            pstmt.setString(8, p.getLastNote());
            pstmt.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    // ---------- writes used while the simulation runs (all use the semaphore) ----------

    public static void saveVitals(Patient p) {
        if (!getSlot()) return;
        String sql = "UPDATE patients SET heart_rate = ?, blood_pressure = ?, temperature = ?, update_count = ? WHERE id = ?";
        try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setInt(1, p.getHeartRate());
            pstmt.setString(2, p.getBloodPressure());
            pstmt.setDouble(3, p.getTemperature());
            pstmt.setInt(4, p.getUpdateCount());
            pstmt.setInt(5, p.getId());
            pstmt.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        } finally {
            releaseSlot();   // very important, otherwise the slots run out and everything hangs
        }
    }

    public static void saveNote(Patient p) {
        if (!getSlot()) return;
        String sql = "UPDATE patients SET note_count = ?, last_note = ? WHERE id = ?";
        try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setInt(1, p.getNoteCount());
            pstmt.setString(2, p.getLastNote());
            pstmt.setInt(3, p.getId());
            pstmt.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        } finally {
            releaseSlot();
        }
    }

    // returns the new lab request id, or -1 if it failed
    public static int insertLabRequest(int patientId, String testName, String nurseName) {
        if (!getSlot()) return -1;
        int newId = -1;
        String sql = "INSERT INTO lab_requests (patient_id, test_name, requested_by, status) VALUES (?, ?, ?, 'PENDING')";
        try (Connection conn = getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            pstmt.setInt(1, patientId);
            pstmt.setString(2, testName);
            pstmt.setString(3, nurseName);
            pstmt.executeUpdate();
            try (ResultSet rs = pstmt.getGeneratedKeys()) {
                if (rs.next()) {
                    newId = rs.getInt(1);
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        } finally {
            releaseSlot();
        }
        return newId;
    }

    public static void completeLabRequest(int requestId, String techName, String result) {
        if (!getSlot()) return;
        String sql = "UPDATE lab_requests SET processed_by = ?, result = ?, status = 'COMPLETED' WHERE id = ?";
        try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, techName);
            pstmt.setString(2, result);
            pstmt.setInt(3, requestId);
            pstmt.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        } finally {
            releaseSlot();
        }
    }

    public static void reviewLabRequest(int requestId, String doctorName) {
        if (!getSlot()) return;
        String sql = "UPDATE lab_requests SET reviewed_by = ?, status = 'REVIEWED' WHERE id = ?";
        try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, doctorName);
            pstmt.setInt(2, requestId);
            pstmt.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        } finally {
            releaseSlot();
        }
    }

    // Reduces stock by 1 AND writes the audit log in the same connection.
    // "AND stock > 0" is a second safety check in SQL, in case the Java check is ever wrong.
    // The caller (MedicineInventory) already holds the ReentrantLock.
    public static boolean dispenseDose(String pharmacistName, int patientId) {
        if (!getSlot()) return false;
        boolean dispensed = false;
        String updateSql = "UPDATE medicine_inventory SET stock = stock - 1 WHERE id = 1 AND stock > 0";
        String auditSql = "INSERT INTO audit_logs (actor, action, details) VALUES (?, 'DISPENSE', ?)";
        try (Connection conn = getConnection();
             PreparedStatement pstmt = conn.prepareStatement(updateSql)) {
            int rows = pstmt.executeUpdate();
            if (rows == 1) {
                try (PreparedStatement auditStmt = conn.prepareStatement(auditSql)) {
                    auditStmt.setString(1, pharmacistName);
                    auditStmt.setString(2, "1 dose to patient " + patientId);
                    auditStmt.executeUpdate();
                }
                dispensed = true;
            }
        } catch (SQLException e) {
            e.printStackTrace();
        } finally {
            releaseSlot();
        }
        return dispensed;
    }

    public static void addAudit(String actor, String action, String details) {
        if (!getSlot()) return;
        String sql = "INSERT INTO audit_logs (actor, action, details) VALUES (?, ?, ?)";
        try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, actor);
            pstmt.setString(2, action);
            pstmt.setString(3, details);
            pstmt.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        } finally {
            releaseSlot();
        }
    }

    // ---------- reads used for the final check in Main ----------

    private static int getOneNumber(String sql) {
        int value = -1;
        try (Connection conn = getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql);
             ResultSet rs = pstmt.executeQuery()) {
            if (rs.next()) {
                value = rs.getInt(1);
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return value;
    }

    public static int getStock() {
        return getOneNumber("SELECT stock FROM medicine_inventory WHERE id = 1");
    }

    public static int countPatients() {
        return getOneNumber("SELECT COUNT(*) FROM patients");
    }

    public static int sumUpdateCount() {
        return getOneNumber("SELECT COALESCE(SUM(update_count), 0) FROM patients");
    }

    public static int sumNoteCount() {
        return getOneNumber("SELECT COALESCE(SUM(note_count), 0) FROM patients");
    }

    public static int countLabByStatus(String status) {
        return getOneNumber("SELECT COUNT(*) FROM lab_requests WHERE status = '" + status + "'");
    }

    public static int countLabTotal() {
        return getOneNumber("SELECT COUNT(*) FROM lab_requests");
    }

    public static int countAudit(String action) {
        return getOneNumber("SELECT COUNT(*) FROM audit_logs WHERE action = '" + action + "'");
    }
}
