// One patient record. Many threads (nurses, doctors) touch the same patient,
// so the methods that change or read the vitals are synchronized.
public class Patient {
    private final int id;
    private final String name;
    private int heartRate;
    private String bloodPressure;
    private double temperature;
    private int updateCount;   // number of vitals updates (used to check for lost updates)
    private int noteCount;     // number of doctor notes
    private String lastNote;

    public Patient(int id, String name) {
        this.id = id;
        this.name = name;
        this.heartRate = 75;
        this.bloodPressure = "120/80";
        this.temperature = 36.6;
        this.updateCount = 0;
        this.noteCount = 0;
        this.lastNote = "";
    }

    // synchronized so heart rate, BP and temperature always change TOGETHER.
    // Without it a doctor could read a half-updated record (new heart rate, old BP)
    // and two nurses could both do updateCount++ at the same time and lose one.
    public synchronized void updateVitals(int hr, String bp, double temp) {
        heartRate = hr;
        bloodPressure = bp;
        temperature = temp;
        updateCount++;
    }

    // same idea for doctor notes
    public synchronized void addNote(String note) {
        lastNote = note;
        noteCount++;
    }

    // read everything under the same lock so the doctor sees a consistent snapshot
    public synchronized String getSummary() {
        return "Patient " + id + " (" + name + ") HR=" + heartRate + " BP=" + bloodPressure
                + " Temp=" + temperature + " updates=" + updateCount + " notes=" + noteCount;
    }

    public int getId() { return id; }
    public String getName() { return name; }
    public synchronized int getHeartRate() { return heartRate; }
    public synchronized String getBloodPressure() { return bloodPressure; }
    public synchronized double getTemperature() { return temperature; }
    public synchronized int getUpdateCount() { return updateCount; }
    public synchronized int getNoteCount() { return noteCount; }
    public synchronized String getLastNote() { return lastNote; }
}
