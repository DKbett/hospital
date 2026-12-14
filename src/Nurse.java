import java.util.Random;
import java.util.concurrent.BlockingQueue;

// Nurse: updates vitals of random patients and sometimes submits a lab request.
public class Nurse implements Runnable {
    private final int nurseId;
    private final PatientRepository repo;
    private final BlockingQueue<LabRequest> labQueue;
    private int requestsSubmitted = 0;
    private int vitalsUpdated = 0;

    public Nurse(int nurseId, PatientRepository repo, BlockingQueue<LabRequest> labQueue) {
        this.nurseId = nurseId;
        this.repo = repo;
        this.labQueue = labQueue;
    }

    @Override
    public void run() {
        String name = "Nurse-" + nurseId;
        Thread.currentThread().setName(name);   // nicer names in the console output
        Random rand = new Random();
        String[] tests = {"Blood Count", "Urinalysis", "Glucose", "Malaria Test", "X-Ray"};

        try {
            for (int i = 0; i < 20; i++) {
                int patientId = rand.nextInt(repo.size()) + 1;
                int hr = 60 + rand.nextInt(60);
                String bp = (100 + rand.nextInt(50)) + "/" + (60 + rand.nextInt(30));
                double temp = 36.0 + rand.nextInt(30) / 10.0;

                repo.updateVitals(patientId, hr, bp, temp);
                vitalsUpdated++;
                System.out.println(name + " updated vitals for patient " + patientId);

                // every 4th round the nurse also asks the lab for a test (5 requests per nurse)
                if (i % 4 == 0) {
                    String test = tests[rand.nextInt(tests.length)];
                    int requestId = DBHelper.insertLabRequest(patientId, test, name);
                    if (requestId > 0) {
                        // BlockingQueue: the nurse just drops the request in and carries on,
                        // she does not need to wait for a technician to be free.
                        labQueue.put(new LabRequest(requestId, patientId, test, name));
                        requestsSubmitted++;
                        System.out.println(name + " submitted lab request #" + requestId + " (" + test + ") for patient " + patientId);
                    }
                }
                Thread.sleep(10 + rand.nextInt(20));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.out.println(name + " was interrupted");
        }
        System.out.println(name + " finished");
    }

    public int getRequestsSubmitted() { return requestsSubmitted; }
    public int getVitalsUpdated() { return vitalsUpdated; }
}
