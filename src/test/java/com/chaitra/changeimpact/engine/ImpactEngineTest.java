package com.chaitra.changeimpact.engine;

import com.chaitra.changeimpact.TestData;
import com.chaitra.changeimpact.domain.ChangeType;
import com.chaitra.changeimpact.engine.model.Availability;
import com.chaitra.changeimpact.engine.model.BookingImpact;
import com.chaitra.changeimpact.engine.model.ImpactStatus;
import com.chaitra.changeimpact.engine.model.ScenarioResult;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class ImpactEngineTest {

    private final ImpactEngine engine = new ImpactEngine(TestData.availability());

    private static BookingImpact impact(ScenarioResult result, String id) {
        return result.impacts().stream().filter(i -> i.bookingId().equals(id)).findFirst().orElseThrow();
    }

    private static LocalDateTime dec(int day, int hour, int minute) {
        return LocalDateTime.of(2026, 12, day, hour, minute);
    }

    @Nested
    class LeaveOnDec25KeepReturn {

        private final ScenarioResult result = engine.simulate(TestData.trip(), ChangeType.DELAY_DEPARTURE, 1, TestData.NOW);

        @Test
        void outboundFlightMovesToChristmasDayAndCheaperFareBecomesCredit() {
            BookingImpact flight = impact(result, "FL-OUT");
            assertThat(flight.status()).isEqualTo(ImpactStatus.RESCHEDULED);
            assertThat(flight.newStart()).isEqualTo(dec(25, 8, 0));
            assertThat(flight.totalCost()).isEqualByComparingTo("0");
            assertThat(flight.costNotes()).anyMatch(n -> n.contains("not refunded"));
        }

        @Test
        void pickupFallsBackToLaterSlotBecauseOfReducedHolidayFleet() {
            BookingImpact pickup = impact(result, "TR-IN");
            assertThat(pickup.status()).isEqualTo(ImpactStatus.ALTERNATIVE);
            assertThat(pickup.newStart()).isEqualTo(dec(25, 18, 30));
            assertThat(pickup.rejectedOptions()).singleElement()
                    .satisfies(r -> assertThat(r.reason()).contains("Reduced Christmas Day fleet"));
            assertThat(pickup.changeFee()).isEqualByComparingTo("0");
            assertThat(pickup.priceDifference()).isEqualByComparingTo("35");
        }

        @Test
        void hotelLosesFirstNightAndChargesTheLateChangePenalty() {
            BookingImpact hotel = impact(result, "HT-1");
            assertThat(hotel.status()).isEqualTo(ImpactStatus.RESCHEDULED);
            assertThat(hotel.newStart()).isEqualTo(dec(25, 15, 0));
            assertThat(hotel.newEnd()).isEqualTo(dec(30, 10, 0));
            assertThat(hotel.changeFee()).isEqualByComparingTo("289");
            assertThat(hotel.priceDifference()).isEqualByComparingTo("-289");
            assertThat(result.hotelNightsChange()).isEqualTo(-1);
        }

        @Test
        void christmasEveDinnerMovesToHotelRestaurantBecauseOriginalIsClosedOnChristmas() {
            BookingImpact dinner = impact(result, "DN-1");
            assertThat(dinner.status()).isEqualTo(ImpactStatus.ALTERNATIVE);
            assertThat(dinner.chosenOption()).contains("Hudson Grill");
            assertThat(dinner.rejectedOptions()).first()
                    .satisfies(r -> assertThat(r.reason()).isEqualTo("Closed on Christmas Day"));
            assertThat(dinner.totalCost()).isEqualByComparingTo("55");
        }

        @Test
        void showAvoidsSecondaryClashesWithTheLightsTourAndTheRescheduledPickup() {
            BookingImpact show = impact(result, "AC-1");
            assertThat(show.status()).isEqualTo(ImpactStatus.ALTERNATIVE);
            assertThat(show.newStart()).isEqualTo(dec(26, 19, 30));
            assertThat(show.rejectedOptions()).extracting(r -> r.reason())
                    .anyMatch(r -> r.contains("Holiday Lights Bus Tour"))
                    .anyMatch(r -> r.contains("Airport pickup"));
            assertThat(result.clashesAvoided()).isEqualTo(2);
        }

        @Test
        void bookingsThatStillFitAreLeftAlone() {
            assertThat(impact(result, "AC-2").status()).isEqualTo(ImpactStatus.UNAFFECTED);
            assertThat(impact(result, "CR-1").status()).isEqualTo(ImpactStatus.UNAFFECTED);
            assertThat(impact(result, "CR-1").reasons()).anyMatch(r -> r.startsWith("Still fits"));
            assertThat(impact(result, "FL-RET").status()).isEqualTo(ImpactStatus.UNAFFECTED);
            assertThat(impact(result, "TR-OUT").availability()).isEqualTo(Availability.NOT_NEEDED);
        }

        @Test
        void totalsAddUp() {
            assertThat(result.affectedCount()).isEqualTo(5);
            assertThat(result.unresolvedCount()).isZero();
            assertThat(result.totalChangeFees()).isEqualByComparingTo("429");
            assertThat(result.totalPriceDifference()).isEqualByComparingTo("-249");
            assertThat(result.totalExtraCost()).isEqualByComparingTo("180");
            assertThat(result.description()).isEqualTo("Leave Fri Dec 25 instead of Thu Dec 24, fly home Wed Dec 30 (as planned).");
        }
    }

    @Nested
    class ShiftWholeTrip {

        private final ScenarioResult result = engine.simulate(TestData.trip(), ChangeType.SHIFT_TRIP, 1, TestData.NOW);

        @Test
        void returnLegMovesIntoNewYearsEvePricing() {
            assertThat(impact(result, "FL-RET").newStart()).isEqualTo(dec(31, 13, 0));
            assertThat(impact(result, "FL-RET").totalCost()).isEqualByComparingTo("260");
            assertThat(impact(result, "TR-OUT").newStart()).isEqualTo(dec(31, 10, 30));
        }

        @Test
        void hotelKeepsSixNightsAtTheNewYearRate() {
            BookingImpact hotel = impact(result, "HT-1");
            assertThat(hotel.newEnd()).isEqualTo(dec(31, 10, 0));
            assertThat(hotel.totalCost()).isEqualByComparingTo("389");
            assertThat(result.hotelNightsChange()).isZero();
        }

        @Test
        void costsMoreThanKeepingTheReturnDate() {
            assertThat(result.totalExtraCost()).isEqualByComparingTo("844");
            assertThat(impact(result, "CR-1").status()).isEqualTo(ImpactStatus.UNAFFECTED);
        }
    }

    @Test
    void changesInsideTheFreeWindowCostNothingExtra() {
        LocalDateTime earlyDecember = LocalDateTime.of(2026, 12, 1, 9, 0);
        ScenarioResult result = engine.simulate(TestData.trip(), ChangeType.DELAY_DEPARTURE, 1, earlyDecember);

        assertThat(impact(result, "HT-1").changeFee()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(impact(result, "DN-1").changeFee()).isEqualByComparingTo(BigDecimal.ZERO);
        // Theatre tickets are never free to exchange.
        assertThat(impact(result, "AC-1").changeFee()).isEqualByComparingTo("50");
    }

    @Test
    void returningLaterExtendsTheHotelWithoutTouchingArrivalDayBookings() {
        ScenarioResult result = engine.simulate(TestData.trip(), ChangeType.DELAY_RETURN, 1, TestData.NOW);

        assertThat(impact(result, "FL-OUT").status()).isEqualTo(ImpactStatus.UNAFFECTED);
        assertThat(impact(result, "DN-1").status()).isEqualTo(ImpactStatus.UNAFFECTED);
        assertThat(impact(result, "HT-1").newStart()).isEqualTo(dec(24, 15, 0));
        assertThat(impact(result, "HT-1").newEnd()).isEqualTo(dec(31, 10, 0));
        assertThat(result.hotelNightsChange()).isEqualTo(1);
    }
}
