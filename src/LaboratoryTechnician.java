import java.util.Random;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Semaphore;

// Lab technician: takes requests from labQueue, runs the test, passes the result to the doctors.
public class LaboratoryTechnician implements Runnable {
    private final int techId;
    private final BlockingQueue<LabRequest> labQueue;       // requests coming in from nurses
    private final BlockingQueue<LabRequest> resultsQueue;   // finished results going to doctors
    private final Semaphore labStations;                    // shared testing machines
    private int processed = 0;

    public LaboratoryTechnician(int techId, BlockingQueue<LabRequest> labQueue,
                                BlockingQueue<LabRequest> resultsQueue, Semaphore labStations) {
        this.techId = techId;
        this.labQueue = labQueue;
        this.resultsQueue = resultsQueue;
        this.labStations = labStations;
    }

    @Override
    public void run() {
        String name = "LabTech-" + techId;
        Thread.currentThread().setName(name);
        Random rand = new Random();

        try {
            while (true) {
                // take() waits (blocks) until a request is available, no busy waiting needed
                LabRequest req = labQueue.take();
                if (req == LabRequest.POISON) {
                    break;   // Main says there is no more work
                }

                // The lab only has a few testing stations (2) but 3 technicians,
                // so the Semaphore makes the extra technician wait for a free station.
                labStations.acquire();
                try {
                    System.out.println(name + " started request #" + req.getId() + " (" + req.getTestName()
                            + ") - free stations left: " + labStations.availablePermits());
                    Thread.sleep(50 + rand.nextInt(100));   // pretend the test takes time
                    String result = rand.nextInt(4) == 0 ? "ABNORMAL" : "NORMAL";
                    req.setResult(result);
                    DBHelper.completeLabRequest(req.getId(), name, result);
                } finally {
                    labStations.release();   // give the station back even if something failed
                }

                processed++;
                resultsQueue.put(req);   // doctors will pick it up from here
                System.out.println(name + " completed request #" + req.getId() + " -> " + req.getResult());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.out.println(name + " was interrupted");
        }
        System.out.println(name + " finished");
    }

    public int getProcessed() { return processed; }
}
