import java.util.Random;

// Pharmacist: tries to dispense 40 doses. Two pharmacists = 80 attempts for only 50 doses,
// so some attempts MUST fail. This tests that stock never goes below 0.
public class Pharmacist implements Runnable {
    private final int pharmacistId;
    private final MedicineInventory inventory;
    private final int numPatients;
    private int dispensed = 0;
    private int failed = 0;

    public Pharmacist(int pharmacistId, MedicineInventory inventory, int numPatients) {
        this.pharmacistId = pharmacistId;
        this.inventory = inventory;
        this.numPatients = numPatients;
    }

    @Override
    public void run() {
        String name = "Pharmacist-" + pharmacistId;
        Thread.currentThread().setName(name);
        Random rand = new Random();

        try {
            for (int i = 0; i < 40; i++) {
                int patientId = rand.nextInt(numPatients) + 1;
                if (inventory.dispenseMed(name, patientId)) {
                    dispensed++;
                } else {
                    failed++;
                }
                Thread.sleep(5 + rand.nextInt(15));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.out.println(name + " was interrupted");
        }
        System.out.println(name + " finished: dispensed=" + dispensed + ", failed=" + failed);
    }

    public int getDispensed() { return dispensed; }
    public int getFailed() { return failed; }
}
