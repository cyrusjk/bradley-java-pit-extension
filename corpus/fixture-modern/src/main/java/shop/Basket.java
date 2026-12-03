package shop;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Shapes a modern service has: records, streams, generics, Optional, a comparator. */
public class Basket {

    public record Line(String sku, int qty, long unitPrice) {}

    private final List<Line> lines = new ArrayList<>();

    public void add(String sku, int qty, long unitPrice) {
        lines.add(new Line(sku, qty, unitPrice));
    }

    public long total() {
        return lines.stream().mapToLong(l -> l.qty() * l.unitPrice()).sum();
    }

    public List<String> skusOver(int threshold) {
        return lines.stream().filter(l -> l.qty() > threshold).map(Line::sku).toList();
    }

    public Optional<Line> heaviest() {
        return lines.stream().max(Comparator.comparingLong(Line::unitPrice));
    }

    public int size() {
        return lines.size();
    }
}
