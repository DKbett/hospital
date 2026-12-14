import java.util.ArrayList;

// Shared repository of all patients. Every nurse and doctor thread uses the SAME
// object, so all access to the list goes through synchronized methods.
public class PatientRepository {
    private final ArrayList<Patient> patientList = new ArrayList<>();

    // synchronized because ArrayList is not thread safe
    public synchronized void addPatient(Patient p) {
        patientList.add(p);
    }

    public synchronized Patient getPatient(int id) {
        return patientList.get(id - 1);   // ids start at 1
    }

    public synchronized int size() {
        return patientList.size();
    }

    // Nurse calls this. We lock the patient while we change memory AND write to the
    // database, so the DB always ends with the same value as memory. If we released
    // the lock before the DB write, nurse A could write to memory first but nurse B
    // could write to the DB first, and they would not match.
    public void updateVitals(int patientId, int hr, String bp, double temp) {
        Patient p = getPatient(patientId);
        synchronized (p) {
            p.updateVitals(hr, bp, temp);
            DBHelper.saveVitals(p);
        }
    }

    // Doctor calls this, same reasoning as updateVitals
    public void addDoctorNote(int patientId, String note) {
        Patient p = getPatient(patientId);
        synchronized (p) {
            p.addNote(note);
            DBHelper.saveNote(p);
        }
    }

    public synchronized int totalVitalUpdates() {
        int total = 0;
        for (Patient p : patientList) {
            total += p.getUpdateCount();
        }
        return total;
    }

    public synchronized int totalNotes() {
        int total = 0;
        for (Patient p : patientList) {
            total += p.getNoteCount();
        }
        return total;
    }
}
