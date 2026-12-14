import java.util.Random;
import java.util.concurrent.BlockingQueue;

// Doctor: writes notes on patient records and retrieves completed lab results.
public class Doctor implements Runnable {
    private final int doctorId;
    private final PatientRepository repo;
    private final BlockingQueue<LabRequest> resultsQueue;
    private int resultsReviewed = 0;
    private int notesWritten = 0;

    public Doctor(int doctorId, PatientRepository repo, BlockingQueue<LabRequest> resultsQueue) {
        this.doctorId = doctorId;
        this.repo = repo;
        this.resultsQueue = resultsQueue;
    }

    @Override
    public void run() {
        String name = "Doctor-" + doctorId;
        Thread.currentThread().setName(name);
        Random rand = new Random();

        try {
            // first the doctor reviews some patient records and adds notes
            // (this happens at the same time as the nurses updating vitals)
            for (int i = 0; i < 10; i++) {
                int patientId = rand.nextInt(repo.size()) + 1;
                System.out.println(name + " reading: " + repo.getPatient(patientId).getSummary());
                repo.addDoctorNote(patientId, "Reviewed by " + name);
                notesWritten++;
                Thread.sleep(20 + rand.nextInt(30));
            }

            // then keep collecting completed lab results until Main sends the poison pill
            while (true) {
                LabRequest req = resultsQueue.take();
                if (req == LabRequest.POISON) {
                    break;
                }
                DBHelper.reviewLabRequest(req.getId(), name);
                resultsReviewed++;
                System.out.println(name + " retrieved result of request #" + req.getId()
                        + " for patient " + req.getPatientId() + ": " + req.getResult());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.out.println(name + " was interrupted");
        }
        System.out.println(name + " finished");
    }

    public int getResultsReviewed() { return resultsReviewed; }
    public int getNotesWritten() { return notesWritten; }
}
