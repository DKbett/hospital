import java.util.ArrayList;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

public class Main {
    static final int NUM_PATIENTS = 100;
    static final int NUM_DOCTORS = 5;
    static final int NUM_NURSES = 10;
    static final int NUM_TECHS = 3;
    static final int NUM_PHARMACISTS = 2;
    static final int STARTING_STOCK = 50;

    public static void main(String[] args) throws InterruptedException {
        System.out.println("=== Hospital simulation starting ===");

        // ---- 1. set up database and shared objects ----
        DBHelper.resetTables();   // so we can run the program many times

        PatientRepository repo = new PatientRepository();
        for (int i = 1; i <= NUM_PATIENTS; i++) {
            Patient p = new Patient(i, "Patient" + i);
            repo.addPatient(p);
            DBHelper.insertPatient(p);
        }
        System.out.println("Loaded " + repo.size() + " patients");

        MedicineInventory inventory = new MedicineInventory(STARTING_STOCK);

        // two BlockingQueues: nurses -> lab techs, and lab techs -> doctors
        BlockingQueue<LabRequest> labQueue = new LinkedBlockingQueue<>();
        BlockingQueue<LabRequest> resultsQueue = new LinkedBlockingQueue<>();

        // only 2 lab testing stations shared by the 3 technicians
        Semaphore labStations = new Semaphore(2);

        // ---- 2. create the workers ----
        ArrayList<Nurse> nurseList = new ArrayList<>();
        ArrayList<Doctor> doctorList = new ArrayList<>();
        ArrayList<LaboratoryTechnician> techList = new ArrayList<>();
        ArrayList<Pharmacist> pharmacistList = new ArrayList<>();

        for (int i = 1; i <= NUM_NURSES; i++) nurseList.add(new Nurse(i, repo, labQueue));
        for (int i = 1; i <= NUM_DOCTORS; i++) doctorList.add(new Doctor(i, repo, resultsQueue));
        for (int i = 1; i <= NUM_TECHS; i++) techList.add(new LaboratoryTechnician(i, labQueue, resultsQueue, labStations));
        for (int i = 1; i <= NUM_PHARMACISTS; i++) pharmacistList.add(new Pharmacist(i, inventory, NUM_PATIENTS));

        // ---- 3. one fixed thread pool per group of workers ----
        ExecutorService nursePool = Executors.newFixedThreadPool(NUM_NURSES);
        ExecutorService doctorPool = Executors.newFixedThreadPool(NUM_DOCTORS);
        ExecutorService techPool = Executors.newFixedThreadPool(NUM_TECHS);
        ExecutorService pharmacistPool = Executors.newFixedThreadPool(NUM_PHARMACISTS);

        // submit everything so all the groups run at the same time
        for (Pharmacist ph : pharmacistList) pharmacistPool.submit(ph);
        for (LaboratoryTechnician t : techList) techPool.submit(t);
        for (Doctor d : doctorList) doctorPool.submit(d);
        for (Nurse n : nurseList) nursePool.submit(n);

        // ---- 4. shut down in the right order ----
        // nurses finish first (they have a fixed amount of work)
        nursePool.shutdown();
        nursePool.awaitTermination(2, TimeUnit.MINUTES);

        // all lab requests are now in labQueue, so send one poison pill per technician
        for (int i = 0; i < NUM_TECHS; i++) labQueue.put(LabRequest.POISON);
        techPool.shutdown();
        techPool.awaitTermination(2, TimeUnit.MINUTES);

        // all results are now in resultsQueue, so one poison pill per doctor
        for (int i = 0; i < NUM_DOCTORS; i++) resultsQueue.put(LabRequest.POISON);
        doctorPool.shutdown();
        doctorPool.awaitTermination(2, TimeUnit.MINUTES);

        pharmacistPool.shutdown();
        pharmacistPool.awaitTermination(2, TimeUnit.MINUTES);

        boolean allStopped = nursePool.isTerminated() && techPool.isTerminated()
                && doctorPool.isTerminated() && pharmacistPool.isTerminated();

        // ---- 5. compare memory with the database ----
        int nurseRequests = 0, nurseVitals = 0, techProcessed = 0, doctorReviewed = 0, doctorNotes = 0;
        for (Nurse n : nurseList) { nurseRequests += n.getRequestsSubmitted(); nurseVitals += n.getVitalsUpdated(); }
        for (LaboratoryTechnician t : techList) techProcessed += t.getProcessed();
        for (Doctor d : doctorList) { doctorReviewed += d.getResultsReviewed(); doctorNotes += d.getNotesWritten(); }
        int phDispensed = 0, phFailed = 0;
        for (Pharmacist ph : pharmacistList) { phDispensed += ph.getDispensed(); phFailed += ph.getFailed(); }

        int dbStock = DBHelper.getStock();
        int dbDispenseLogs = DBHelper.countAudit("DISPENSE");

        System.out.println();
        System.out.println("=== FINAL REPORT ===");
        System.out.println("Medicine: memory stock=" + inventory.getStock() + ", DB stock=" + dbStock
                + ", dispensed (memory)=" + inventory.getTotalDispensed() + ", DISPENSE audit rows=" + dbDispenseLogs
                + ", failed attempts=" + phFailed);
        System.out.println("Patients in DB: " + DBHelper.countPatients());
        System.out.println("Vitals updates: nurses did " + nurseVitals + ", patients in memory=" + repo.totalVitalUpdates()
                + ", DB sum=" + DBHelper.sumUpdateCount());
        System.out.println("Doctor notes: doctors wrote " + doctorNotes + ", patients in memory=" + repo.totalNotes()
                + ", DB sum=" + DBHelper.sumNoteCount());
        System.out.println("Lab requests: submitted=" + nurseRequests + ", processed=" + techProcessed
                + ", reviewed=" + doctorReviewed + " | DB total=" + DBHelper.countLabTotal()
                + ", PENDING=" + DBHelper.countLabByStatus("PENDING")
                + ", COMPLETED=" + DBHelper.countLabByStatus("COMPLETED")
                + ", REVIEWED=" + DBHelper.countLabByStatus("REVIEWED"));

        boolean ok = true;
        ok &= check("stock never below 0", dbStock >= 0 && inventory.getStock() >= 0);
        ok &= check("memory stock == DB stock", inventory.getStock() == dbStock);
        ok &= check("dispensed + remaining == 50", inventory.getTotalDispensed() + dbStock == STARTING_STOCK);
        ok &= check("dispensed (memory) == DISPENSE audit rows", inventory.getTotalDispensed() == dbDispenseLogs);
        ok &= check("pharmacist totals match inventory", phDispensed == inventory.getTotalDispensed());
        ok &= check("all 100 patients in DB", DBHelper.countPatients() == NUM_PATIENTS);
        ok &= check("no lost vitals updates (memory)", repo.totalVitalUpdates() == nurseVitals);
        ok &= check("no lost vitals updates (DB)", DBHelper.sumUpdateCount() == nurseVitals);
        ok &= check("no lost doctor notes (memory and DB)", repo.totalNotes() == doctorNotes && DBHelper.sumNoteCount() == doctorNotes);
        ok &= check("every lab request processed and reviewed",
                nurseRequests == techProcessed && techProcessed == doctorReviewed
                && DBHelper.countLabByStatus("REVIEWED") == nurseRequests && DBHelper.countLabTotal() == nurseRequests);
        ok &= check("queues are empty", labQueue.isEmpty() && resultsQueue.isEmpty());
        ok &= check("all thread pools terminated", allStopped);

        System.out.println(ok ? "=== ALL CHECKS PASSED ===" : "=== SOME CHECKS FAILED ===");
        if (!ok) {
            System.exit(1);
        }
    }

    private static boolean check(String what, boolean passed) {
        System.out.println((passed ? "[PASS] " : "[FAIL] ") + what);
        return passed;
    }
}
