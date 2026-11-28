package travel.thai.pricing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

public final class Money {
    private Money() {}
    public static BigDecimal passengerUnits(int adults, List<Integer> ages) {
        BigDecimal units = BigDecimal.valueOf(adults);
        for (int age : ages) {
            if (age < 3) continue;
            units = units.add(age < 12 ? new BigDecimal("0.65") : BigDecimal.ONE);
        }
        return units;
    }
    public static long amount(long base, BigDecimal quantity, BigDecimal multiplier) {
        return amount(BigDecimal.valueOf(base),quantity,multiplier);
    }
    public static long amount(BigDecimal base, BigDecimal quantity, BigDecimal multiplier) {
        return base.multiply(quantity).multiply(multiplier)
            .setScale(0,RoundingMode.HALF_UP).longValueExact();
    }
    public static long deposit(long total, int percent) {
        return Math.max(1,amount(total,BigDecimal.ONE,BigDecimal.valueOf(percent,2)));
    }
}
