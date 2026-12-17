package com.pawcare.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.pawcare.dto.CreateStayRequest;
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
}
