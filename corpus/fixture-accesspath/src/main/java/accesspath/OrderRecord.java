package accesspath;

/** P8.6 fixture: an entity record at a persistence boundary; field writes are suppressed. */
@Entity
public final class OrderRecord {

    private int quantity;

    public void setQuantity(int quantity) {
        this.quantity = quantity;
    }

    public int total() {
        return 9;
    }
}
