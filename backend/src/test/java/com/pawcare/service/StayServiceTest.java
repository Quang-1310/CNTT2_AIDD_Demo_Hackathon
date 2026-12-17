package com.pawcare.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.pawcare.dto.CreateStayRequest;
import com.pawcare.dto.StayResponse;
import com.pawcare.entity.KennelType;
import com.pawcare.entity.Stay;
import com.pawcare.entity.StayStatus;
import com.pawcare.exception.BadRequestException;
import com.pawcare.exception.ConflictException;
import com.pawcare.exception.NotFoundException;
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

  private StayService stayService;

  @BeforeEach
  void setUp() {
    stayService = new StayService(stayRepository, "2026-12-20");
  }

  @Test
  void listStays_trimsPetNameAndRejectsInvalidStatus() {
    Stay milo = new Stay();
    milo.setId(1L);
    milo.setPetName("Milo");
    milo.setOwnerName("Nguyen Minh Anh");
    milo.setKennelType(KennelType.SMALL);
    milo.setCheckInDate(LocalDate.of(2026, 12, 25));
    milo.setNights(2);
    milo.setTotalPrice(400_000);
    milo.setStatus(StayStatus.BOOKED);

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
    Stay booked = new Stay();
    booked.setId(1L);
    booked.setPetName("Milo");
    booked.setOwnerName("Nguyen Minh Anh");
    booked.setKennelType(KennelType.SMALL);
    booked.setCheckInDate(LocalDate.of(2026, 12, 25));
    booked.setNights(2);
    booked.setTotalPrice(400_000);
    booked.setStatus(StayStatus.BOOKED);

    when(stayRepository.findById(1L)).thenReturn(Optional.of(booked));
    when(stayRepository.save(any(Stay.class))).thenAnswer(inv -> inv.getArgument(0));

    StayResponse cancelled = stayService.cancelStay(1L);
    assertEquals(StayStatus.CANCELLED, cancelled.status());
    verify(stayRepository).save(booked);

    assertThrows(ConflictException.class, () -> stayService.cancelStay(1L));

    when(stayRepository.findById(999L)).thenReturn(Optional.empty());
    assertThrows(NotFoundException.class, () -> stayService.cancelStay(999L));
  }
}

