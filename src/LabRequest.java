// A lab request that travels: Nurse -> labQueue -> LabTechnician -> resultsQueue -> Doctor
public class LabRequest {
    // special "poison pill" object. Main puts it in a queue to tell the
    // consumer threads "no more work, you can stop now".
    public static final LabRequest POISON = new LabRequest(-1, -1, "STOP", "system");

    private final int id;          // id from the lab_requests table
    private final int patientId;
    private final String testName;
    private final String requestedBy;
    private String result;

    public LabRequest(int id, int patientId, String testName, String requestedBy) {
        this.id = id;
        this.patientId = patientId;
        this.testName = testName;
        this.requestedBy = requestedBy;
    }

    public int getId() { return id; }
    public int getPatientId() { return patientId; }
    public String getTestName() { return testName; }
    public String getRequestedBy() { return requestedBy; }
    public String getResult() { return result; }
    public void setResult(String result) { this.result = result; }
}
