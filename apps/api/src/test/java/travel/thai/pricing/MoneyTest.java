package travel.thai.pricing;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class MoneyTest {
    @Test void distinguishesChildBands(){
        assertEquals(new BigDecimal("3.65"),Money.passengerUnits(2,List.of(2,3,11,12)).subtract(new BigDecimal("0.65")));
        assertEquals(new BigDecimal("4.30"),Money.passengerUnits(2,List.of(2,3,11,12)));
    }
    @Test void roundsInMinorUnits(){
        assertEquals(101,Money.amount(201,new BigDecimal("0.5"),BigDecimal.ONE));
        assertEquals(228,Money.amount(100,new BigDecimal("1.9"),new BigDecimal("1.2")));
    }
    @Test void splitsDeposit(){
        assertEquals(1_500_000,Money.deposit(5_000_000,30));
        assertEquals(1,Money.deposit(1,1));
        assertEquals(301,Money.deposit(301,100));
    }
    @Test void hotelStockCoversEachNight(){
        var start=LocalDate.of(2027,1,1);
        assertEquals(3,QuoteController.stockDays(start,start.plusDays(3),"ROOM_NIGHT"));
        assertEquals(1,QuoteController.stockDays(start,start.plusDays(3),"PERSON"));
    }
}
