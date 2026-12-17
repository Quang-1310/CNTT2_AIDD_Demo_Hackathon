package com.pawcare.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.pawcare.dto.CompleteStayRequest;
import com.pawcare.dto.CreateStayRequest;
import com.pawcare.dto.DailyReportResponse;
import com.pawcare.dto.RescheduleLogResponse;
import com.pawcare.dto.RescheduleRequest;
import com.pawcare.dto.RescheduleResponse;
import com.pawcare.dto.StayResponse;
import com.pawcare.entity.KennelType;
import com.pawcare.entity.RescheduleLog;
import com.pawcare.entity.Stay;
import com.pawcare.entity.StayStatus;
import com.pawcare.exception.BadRequestException;
import com.pawcare.exception.ConflictException;
import com.pawcare.exception.NotFoundException;
import com.pawcare.repository.RescheduleLogRepository;
import com.pawcare.repository.StayRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class StayServiceTest {

  @Mock private StayRepository stayRepository;
  @Mock private RescheduleLogRepository rescheduleLogRepository;

  private StayService stayService;

  @BeforeEach
  void setUp() {
    stayService = new StayService(stayRepository, rescheduleLogRepository, "2026-12-20");
  }

  private Stay buildStay(
      Long id, String petName, KennelType kennelType, LocalDate checkInDate, int nights, int totalPrice, StayStatus status) {
    Stay stay = new Stay();
    stay.setId(id);
    stay.setPetName(petName);
    stay.setOwnerName("Owner");
    stay.setKennelType(kennelType);
    stay.setCheckInDate(checkInDate);
    stay.setNights(nights);
    stay.setTotalPrice(totalPrice);
    stay.setStatus(status);
    stay.setRescheduleCount(0);
    stay.setTotalFee(0);
    stay.setDiscount(0);
    return stay;
  }

  @Test
  void listStays_trimsPetNameAndRejectsInvalidStatus() {
    Stay milo = buildStay(1L, "Milo", KennelType.SMALL, LocalDate.of(2026, 12, 25), 2, 400_000, StayStatus.BOOKED);
    when(stayRepository.searchStays("milo", StayStatus.BOOKED)).thenReturn(List.of(milo));

    List<StayResponse> result = stayService.listStays(" milo ", "BOOKED");
    assertEquals(1, result.size());
    assertEquals("Milo", result.get(0).petName());

    assertThrows(BadRequestException.class, () -> stayService.listStays(null, "INVALID"));
  }

  @Test
  void createStay_calculatesTotalPriceAndPersistsBooked() {
    when(stayRepository.countByCheckInDateAndKennelTypeAndStatus(
            LocalDate.of(2026, 12, 27), KennelType.LARGE, StayStatus.BOOKED))
        .thenReturn(0L);
    when(stayRepository.save(any(Stay.class)))
        .thenAnswer(
            inv -> {
              Stay s = inv.getArgument(0);
              s.setId(10L);
              return s;
            });

    StayResponse created =
        stayService.createStay(
            new CreateStayRequest("Buddy", "Le An", "LARGE", "2026-12-27", 3));

    assertEquals(10L, created.id());
    assertEquals(750_000, created.totalPrice());
    assertEquals(StayStatus.BOOKED, created.status());
  }

  @Test
  void createStay_rejectsInvalidDatesNightsAndFullCapacity() {
    assertThrows(
        BadRequestException.class,
        () ->
            stayService.createStay(
                new CreateStayRequest("Buddy", "Le An", "SMALL", "2026-02-31", 2)));
    assertThrows(
        BadRequestException.class,
        () ->
            stayService.createStay(
                new CreateStayRequest("Buddy", "Le An", "SMALL", "2026-12-19", 2)));
    assertThrows(
        BadRequestException.class,
        () ->
            stayService.createStay(
                new CreateStayRequest("Buddy", "Le An", "SMALL", "2026-12-25", 31)));
    assertThrows(
        BadRequestException.class,
        () ->
            stayService.createStay(
                new CreateStayRequest("Buddy", "Le An", "SMALL", "2026-12-25", 1.5)));

    when(stayRepository.countByCheckInDateAndKennelTypeAndStatus(
            LocalDate.of(2026, 12, 26), KennelType.SMALL, StayStatus.BOOKED))
        .thenReturn(4L);

    assertThrows(
        ConflictException.class,
        () ->
            stayService.createStay(
                new CreateStayRequest("Buddy", "Le An", "SMALL", "2026-12-26", 1)));
  }

  @Test
  void cancelStay_transitionsBookedToCancelledAndRejectsOthers() {
    Stay booked = buildStay(1L, "Milo", KennelType.SMALL, LocalDate.of(2026, 12, 25), 2, 400_000, StayStatus.BOOKED);

    when(stayRepository.findById(1L)).thenReturn(Optional.of(booked));
    when(stayRepository.save(any(Stay.class))).thenAnswer(inv -> inv.getArgument(0));

    StayResponse cancelled = stayService.cancelStay(1L);
    assertEquals(StayStatus.CANCELLED, cancelled.status());
    verify(stayRepository).save(booked);

    assertThrows(ConflictException.class, () -> stayService.cancelStay(1L));

    when(stayRepository.findById(999L)).thenReturn(Optional.empty());
    assertThrows(NotFoundException.class, () -> stayService.cancelStay(999L));
  }

  @Test
  void rescheduleStay_calculatesFeeTiersAndPersistsLogs() {
    // >= 3 days notice -> 0%
    Stay milo = buildStay(1L, "Milo", KennelType.SMALL, LocalDate.of(2026, 12, 25), 2, 400_000, StayStatus.BOOKED);
    when(stayRepository.findById(1L)).thenReturn(Optional.of(milo));
    when(stayRepository.countByCheckInDateAndKennelTypeAndStatus(
            LocalDate.of(2026, 12, 28), KennelType.SMALL, StayStatus.BOOKED))
        .thenReturn(0L);
    when(stayRepository.save(any(Stay.class))).thenAnswer(inv -> inv.getArgument(0));
    when(rescheduleLogRepository.save(any(RescheduleLog.class)))
        .thenAnswer(
            inv -> {
              RescheduleLog log = inv.getArgument(0);
              log.setId(1L);
              return log;
            });
    when(rescheduleLogRepository.findByStayIdOrderByIdAsc(1L))
        .thenAnswer(
            inv -> {
              RescheduleLog log = new RescheduleLog();
              log.setId(1L);
              log.setStay(milo);
              log.setOldCheckInDate(LocalDate.of(2026, 12, 25));
              log.setNewCheckInDate(LocalDate.of(2026, 12, 28));
              log.setNoticeDays(5);
              log.setFee(0);
              log.setPerformedAt(LocalDate.of(2026, 12, 20));
              return List.of(log);
            });

    RescheduleResponse freeRes = stayService.rescheduleStay(1L, new RescheduleRequest("2026-12-28"));
    assertEquals(0, freeRes.fee());
    assertEquals(0, freeRes.stay().totalFee());
    assertEquals(1, freeRes.stay().rescheduleCount());
    assertEquals(1, freeRes.history().size());

    // 1-2 days notice -> 15%
    Stay bong = buildStay(2L, "Bong", KennelType.SMALL, LocalDate.of(2026, 12, 22), 3, 600_000, StayStatus.BOOKED);
    when(stayRepository.findById(2L)).thenReturn(Optional.of(bong));
    when(stayRepository.countByCheckInDateAndKennelTypeAndStatus(
            LocalDate.of(2026, 12, 29), KennelType.SMALL, StayStatus.BOOKED))
        .thenReturn(0L);
    when(rescheduleLogRepository.findByStayIdOrderByIdAsc(2L)).thenReturn(List.of());

    RescheduleResponse midRes = stayService.rescheduleStay(2L, new RescheduleRequest("2026-12-29"));
    assertEquals(90_000, midRes.fee());
    assertEquals(90_000, midRes.stay().totalFee());

    // 0 days notice -> 30%
    Stay lucky = buildStay(3L, "Lucky", KennelType.LARGE, LocalDate.of(2026, 12, 20), 2, 500_000, StayStatus.BOOKED);
    when(stayRepository.findById(3L)).thenReturn(Optional.of(lucky));
    when(stayRepository.countByCheckInDateAndKennelTypeAndStatus(
            LocalDate.of(2026, 12, 26), KennelType.LARGE, StayStatus.BOOKED))
        .thenReturn(0L);
    when(rescheduleLogRepository.findByStayIdOrderByIdAsc(3L)).thenReturn(List.of());

    RescheduleResponse sameDayRes = stayService.rescheduleStay(3L, new RescheduleRequest("2026-12-26"));
    assertEquals(150_000, sameDayRes.fee());
    assertEquals(150_000, sameDayRes.stay().totalFee());
  }

  @Test
  void rescheduleStay_enforcesLimitCapacityStatusAndDateRules() {
    Stay stay = buildStay(1L, "Milo", KennelType.SMALL, LocalDate.of(2026, 12, 25), 2, 400_000, StayStatus.BOOKED);
    when(stayRepository.findById(1L)).thenReturn(Optional.of(stay));

    // Same date / past date / invalid date -> 400
    assertThrows(BadRequestException.class, () -> stayService.rescheduleStay(1L, new RescheduleRequest("2026-12-25")));
    assertThrows(BadRequestException.class, () -> stayService.rescheduleStay(1L, new RescheduleRequest("2026-12-19")));
    assertThrows(BadRequestException.class, () -> stayService.rescheduleStay(1L, new RescheduleRequest("2026-02-30")));

    // Capacity full on 2026-12-26 -> 409
    when(stayRepository.countByCheckInDateAndKennelTypeAndStatus(
            LocalDate.of(2026, 12, 26), KennelType.SMALL, StayStatus.BOOKED))
        .thenReturn(4L);
    assertThrows(ConflictException.class, () -> stayService.rescheduleStay(1L, new RescheduleRequest("2026-12-26")));

    // Max 2 reschedules -> 3rd attempt 409
    stay.setRescheduleCount(2);
    assertThrows(ConflictException.class, () -> stayService.rescheduleStay(1L, new RescheduleRequest("2026-12-28")));

    // Past check-in date (< TODAY) -> 409
    Stay pastBooked = buildStay(8L, "Old", KennelType.SMALL, LocalDate.of(2026, 12, 19), 1, 200_000, StayStatus.BOOKED);
    when(stayRepository.findById(8L)).thenReturn(Optional.of(pastBooked));
    assertThrows(ConflictException.class, () -> stayService.rescheduleStay(8L, new RescheduleRequest("2026-12-22")));

    // Cancelled stay -> 409
    Stay cancelled = buildStay(4L, "Kiki", KennelType.SMALL, LocalDate.of(2026, 12, 28), 1, 200_000, StayStatus.CANCELLED);
    when(stayRepository.findById(4L)).thenReturn(Optional.of(cancelled));
    assertThrows(ConflictException.class, () -> stayService.rescheduleStay(4L, new RescheduleRequest("2026-12-29")));

    // History on unknown id -> 404
    when(stayRepository.findById(999L)).thenReturn(Optional.empty());
    assertThrows(NotFoundException.class, () -> stayService.getRescheduleHistory(999L));

    when(stayRepository.findById(1L)).thenReturn(Optional.of(stay));
    when(rescheduleLogRepository.findByStayIdOrderByIdAsc(1L)).thenReturn(List.of());
    List<RescheduleLogResponse> emptyHistory = stayService.getRescheduleHistory(1L);
    assertEquals(0, emptyHistory.size());
  }

  @Test
  void completeStay_appliesPaw10CapAndBlocksSubsequentMutations() {
    // Stay #2: 600_000, 3 nights, totalFee = 90_000 -> PAW10 discount = 60_000 -> final = 630_000
    Stay bong = buildStay(2L, "Bong", KennelType.SMALL, LocalDate.of(2026, 12, 29), 3, 600_000, StayStatus.BOOKED);
    bong.setTotalFee(90_000);
    when(stayRepository.findById(2L)).thenReturn(Optional.of(bong));
    when(stayRepository.save(any(Stay.class))).thenAnswer(inv -> inv.getArgument(0));

    StayResponse completed = stayService.completeStay(2L, new CompleteStayRequest("PAW10"));
    assertEquals(StayStatus.COMPLETED, completed.status());
    assertEquals("PAW10", completed.loyaltyCode());
    assertEquals(60_000, completed.discount());
    assertEquals(630_000, completed.finalAmount());

    // After COMPLETED, cancel/reschedule/complete again -> 409
    assertThrows(ConflictException.class, () -> stayService.cancelStay(2L));
    assertThrows(ConflictException.class, () -> stayService.rescheduleStay(2L, new RescheduleRequest("2026-12-30")));
    assertThrows(ConflictException.class, () -> stayService.completeStay(2L, null));

    // Cap at 100_000 VND (e.g. LARGE 6 nights = 1_500_000 -> 10% = 150_000 capped to 100_000)
    Stay bigStay = buildStay(10L, "Big", KennelType.LARGE, LocalDate.of(2026, 12, 25), 6, 1_500_000, StayStatus.BOOKED);
    when(stayRepository.findById(10L)).thenReturn(Optional.of(bigStay));
    StayResponse bigCompleted = stayService.completeStay(10L, new CompleteStayRequest("PAW10"));
    assertEquals(100_000, bigCompleted.discount());
    assertEquals(1_400_000, bigCompleted.finalAmount());
  }

  @Test
  void completeStay_rejectsInvalidCodesAndShortStays() {
    Stay oneNight = buildStay(6L, "Su", KennelType.SMALL, LocalDate.of(2026, 12, 26), 1, 200_000, StayStatus.BOOKED);
    when(stayRepository.findById(6L)).thenReturn(Optional.of(oneNight));

    assertThrows(BadRequestException.class, () -> stayService.completeStay(6L, new CompleteStayRequest("PAW10")));
    assertThrows(BadRequestException.class, () -> stayService.completeStay(6L, new CompleteStayRequest("VIP20")));

    // Completing 1-night stay without loyalty code succeeds with 0 discount
    when(stayRepository.save(any(Stay.class))).thenAnswer(inv -> inv.getArgument(0));
    StayResponse noCode = stayService.completeStay(6L, new CompleteStayRequest(""));
    assertEquals(0, noCode.discount());
    assertEquals(200_000, noCode.finalAmount());
  }

  @Test
  void getDailyReport_aggregatesCapacityAndCompletedRevenue() {
    LocalDate date = LocalDate.of(2026, 12, 26);
    when(stayRepository.countByCheckInDateAndKennelTypeAndStatus(date, KennelType.SMALL, StayStatus.BOOKED))
        .thenReturn(4L);
    when(stayRepository.countByCheckInDateAndKennelTypeAndStatus(date, KennelType.LARGE, StayStatus.BOOKED))
        .thenReturn(1L);

    Stay completed1 = buildStay(2L, "Bong", KennelType.SMALL, date, 3, 600_000, StayStatus.COMPLETED);
    completed1.setTotalFee(90_000);
    completed1.setDiscount(60_000);
    completed1.setFinalAmount(630_000);

    // Pre-seeded COMPLETED stay where finalAmount might initially be null
    Stay completed2 = buildStay(5L, "Max", KennelType.LARGE, date, 2, 500_000, StayStatus.COMPLETED);
    completed2.setFinalAmount(null);

    when(stayRepository.findByCheckInDateAndStatus(date, StayStatus.COMPLETED))
        .thenReturn(List.of(completed1, completed2));

    DailyReportResponse report = stayService.getDailyReport("2026-12-26");
    assertEquals(4, report.smallCapacity().used());
    assertEquals(0, report.smallCapacity().available());
    assertEquals(1, report.largeCapacity().used());
    assertEquals(3, report.largeCapacity().available());
    assertEquals(2, report.completedCount());
    assertEquals(1_100_000, report.grossRevenue());
    assertEquals(90_000, report.totalRescheduleFee());
    assertEquals(60_000, report.totalDiscount());
    assertEquals(1_130_000, report.netRevenue());

    assertThrows(BadRequestException.class, () -> stayService.getDailyReport(null));
    assertThrows(BadRequestException.class, () -> stayService.getDailyReport("2026-02-31"));
  }
}
