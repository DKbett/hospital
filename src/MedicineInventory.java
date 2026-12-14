import java.util.concurrent.locks.ReentrantLock;

// Shared stock of one medicine. Both pharmacists use the same object.
public class MedicineInventory {
    private int stock;
    private int totalDispensed = 0;
    // We use a ReentrantLock here (instead of synchronized) because dispensing is a
    // "check stock, then reduce stock, then update DB" sequence that must be done as
    // ONE step. The lock is fair so the two pharmacists take turns.
    private final ReentrantLock lock = new ReentrantLock(true);

    public MedicineInventory(int startingStock) {
        this.stock = startingStock;
    }

    // returns true if a dose was given, false if we ran out
    public boolean dispenseMed(String pharmacistName, int patientId) {
        lock.lock();
        try {
            if (stock <= 0) {
                // checked inside the lock, so stock can never go below 0
                System.out.println(Thread.currentThread().getName() + ": OUT OF STOCK for patient " + patientId);
                DBHelper.addAudit(pharmacistName, "DISPENSE_FAILED", "patient " + patientId + " - no stock");
                return false;
            }
            boolean savedInDb = DBHelper.dispenseDose(pharmacistName, patientId);
            if (!savedInDb) {
                return false;   // DB did not change, so do not change memory either
            }
            stock--;
            totalDispensed++;
            System.out.println(Thread.currentThread().getName() + ": dispensed 1 dose to patient "
                    + patientId + " (stock left: " + stock + ")");
            return true;
        } finally {
            lock.unlock();   // always unlock, even if something throws
        }
    }

    public int getStock() {
        lock.lock();
        try {
            return stock;
        } finally {
            lock.unlock();
        }
    }

    public int getTotalDispensed() {
        lock.lock();
        try {
            return totalDispensed;
        } finally {
            lock.unlock();
        }
    }
}
