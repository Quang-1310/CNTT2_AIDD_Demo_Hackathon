package com.pawcare.service;

import com.pawcare.dto.CompleteStayRequest;
import com.pawcare.dto.CreateStayRequest;
import com.pawcare.dto.DailyReportResponse;
import com.pawcare.dto.KennelCapacityDto;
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
import com.pawcare.util.DateUtils;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StayService {

  public static final int MAX_DAILY_CAPACITY_PER_KENNEL = 4;
  public static final int MAX_RESCHEDULE_COUNT = 2;
  public static final int MIN_NIGHTS = 1;
  public static final int MAX_NIGHTS = 30;
  public static final String LOYALTY_CODE_PAW10 = "PAW10";
  public static final int MAX_PAW10_DISCOUNT = 100_000;

  private final StayRepository stayRepository;
  private final RescheduleLogRepository rescheduleLogRepository;
  private final LocalDate today;

  public StayService(
      StayRepository stayRepository,
      RescheduleLogRepository rescheduleLogRepository,
      @Value("${pawcare.today:2026-12-20}") String configuredToday) {
    this.stayRepository = stayRepository;
    this.rescheduleLogRepository = rescheduleLogRepository;
    this.today = DateUtils.parseStrictDate(configuredToday, "pawcare.today");
  }

  @Transactional(readOnly = true)
  public List<StayResponse> listStays(String petName, String statusRaw) {
    String normalizedPetName = normalizeOptionalText(petName);
    StayStatus statusFilter = null;
    if (statusRaw != null && !statusRaw.isBlank()) {
      statusFilter = StayStatus.parse(statusRaw);
    }
    return stayRepository.searchStays(normalizedPetName, statusFilter).stream()
        .map(StayResponse::from)
        .toList();
  }

  @Transactional
  public StayResponse createStay(CreateStayRequest request) {
    if (request == null) {
      throw new BadRequestException("Request body is required.");
    }
    String petName = requireNonBlank(request.petName(), "petName");
    String ownerName = requireNonBlank(request.ownerName(), "ownerName");
    KennelType kennelType = KennelType.parse(request.kennelType());
    LocalDate checkInDate = DateUtils.parseStrictDate(request.checkInDate(), "checkInDate");

    if (checkInDate.isBefore(today)) {
      throw new BadRequestException("checkInDate must not be before TODAY (" + today + ").");
    }

    int nights = parseValidNights(request.nights());
    ensureDailyCapacityAvailable(checkInDate, kennelType);

    Stay stay = new Stay();
    stay.setPetName(petName);
    stay.setOwnerName(ownerName);
    stay.setKennelType(kennelType);
    stay.setCheckInDate(checkInDate);
    stay.setNights(nights);
    stay.setTotalPrice(kennelType.getPricePerNight() * nights);
    stay.setStatus(StayStatus.BOOKED);
    stay.setRescheduleCount(0);
    stay.setTotalFee(0);
    stay.setDiscount(0);

    return StayResponse.from(stayRepository.save(stay));
  }

  @Transactional
  public StayResponse cancelStay(Long id) {
    Stay stay = findStayOrThrow(id);

    if (stay.getStatus() != StayStatus.BOOKED) {
      throw new ConflictException(
          "Only BOOKED stays can be cancelled. Current status: " + stay.getStatus());
    }

    stay.setStatus(StayStatus.CANCELLED);
    return StayResponse.from(stayRepository.save(stay));
  }

  @Transactional
  public RescheduleResponse rescheduleStay(Long id, RescheduleRequest request) {
    if (request == null) {
      throw new BadRequestException("Request body is required.");
    }

    Stay stay = findStayOrThrow(id);
    if (stay.getStatus() != StayStatus.BOOKED) {
      throw new ConflictException(
          "Only BOOKED stays can be rescheduled. Current status: " + stay.getStatus());
    }

    LocalDate newCheckInDate = DateUtils.parseStrictDate(request.newCheckInDate(), "newCheckInDate");
    LocalDate oldCheckInDate = stay.getCheckInDate();

    if (newCheckInDate.equals(oldCheckInDate)) {
      throw new BadRequestException(
          "newCheckInDate must be different from the current checkInDate (" + oldCheckInDate + ").");
    }
    if (newCheckInDate.isBefore(today)) {
      throw new BadRequestException("newCheckInDate must not be before TODAY (" + today + ").");
    }

    long noticeDays = ChronoUnit.DAYS.between(today, oldCheckInDate);
    if (noticeDays < 0) {
      throw new ConflictException(
          "Cannot reschedule stay past its check-in date (" + oldCheckInDate + ").");
    }
    if (stay.getRescheduleCount() >= MAX_RESCHEDULE_COUNT) {
      throw new ConflictException(
          "Maximum reschedule limit (" + MAX_RESCHEDULE_COUNT + ") reached for stay #" + id + ".");
    }

    ensureDailyCapacityAvailable(newCheckInDate, stay.getKennelType());

    int fee = calculateRescheduleFee(stay.getTotalPrice(), noticeDays);

    stay.setCheckInDate(newCheckInDate);
    stay.setRescheduleCount(stay.getRescheduleCount() + 1);
    stay.setTotalFee(stay.getTotalFee() + fee);
    Stay savedStay = stayRepository.save(stay);

    RescheduleLog log = new RescheduleLog();
    log.setStay(savedStay);
    log.setOldCheckInDate(oldCheckInDate);
    log.setNewCheckInDate(newCheckInDate);
    log.setNoticeDays(Math.toIntExact(noticeDays));
    log.setFee(fee);
    log.setPerformedAt(today);
    rescheduleLogRepository.save(log);

    List<RescheduleLogResponse> history =
        rescheduleLogRepository.findByStayIdOrderByIdAsc(id).stream()
            .map(RescheduleLogResponse::from)
            .toList();

    return new RescheduleResponse(StayResponse.from(savedStay), fee, history);
  }

  @Transactional(readOnly = true)
  public List<RescheduleLogResponse> getRescheduleHistory(Long id) {
    findStayOrThrow(id);
    return rescheduleLogRepository.findByStayIdOrderByIdAsc(id).stream()
        .map(RescheduleLogResponse::from)
        .toList();
  }

  @Transactional
  public StayResponse completeStay(Long id, CompleteStayRequest request) {
    Stay stay = findStayOrThrow(id);
    if (stay.getStatus() != StayStatus.BOOKED) {
      throw new ConflictException(
          "Only BOOKED stays can be completed. Current status: " + stay.getStatus());
    }

    String rawCode = request == null ? null : request.loyaltyCode();
    String appliedCode = null;
    int discount = 0;

    if (rawCode != null && !rawCode.isBlank()) {
      String trimmedCode = rawCode.trim();
      if (!LOYALTY_CODE_PAW10.equals(trimmedCode)) {
        throw new BadRequestException("Invalid loyaltyCode: " + trimmedCode);
      }
      if (stay.getNights() < 2) {
        throw new BadRequestException(
            "loyaltyCode PAW10 is only applicable for stays with at least 2 nights.");
      }
      discount = Math.min(MAX_PAW10_DISCOUNT, (int) Math.round(stay.getTotalPrice() * 0.10d));
      appliedCode = LOYALTY_CODE_PAW10;
    }

    int finalAmount = stay.getTotalPrice() + stay.getTotalFee() - discount;
    stay.setLoyaltyCode(appliedCode);
    stay.setDiscount(discount);
    stay.setFinalAmount(finalAmount);
    stay.setStatus(StayStatus.COMPLETED);

    return StayResponse.from(stayRepository.save(stay));
  }

  @Transactional(readOnly = true)
  public DailyReportResponse getDailyReport(String dateRaw) {
    LocalDate reportDate = DateUtils.parseStrictDate(dateRaw, "date");

    KennelCapacityDto smallCapacity = buildCapacityDto(reportDate, KennelType.SMALL);
    KennelCapacityDto largeCapacity = buildCapacityDto(reportDate, KennelType.LARGE);

    List<Stay> completedStays =
        stayRepository.findByCheckInDateAndStatus(reportDate, StayStatus.COMPLETED);

    int grossRevenue = 0;
    int totalRescheduleFee = 0;
    int totalDiscount = 0;
    int netRevenue = 0;

    for (Stay stay : completedStays) {
      int price = stay.getTotalPrice();
      int fee = stay.getTotalFee();
      int disc = stay.getDiscount();
      int net = stay.getFinalAmount() != null ? stay.getFinalAmount() : (price + fee - disc);

      grossRevenue += price;
      totalRescheduleFee += fee;
      totalDiscount += disc;
      netRevenue += net;
    }

    return new DailyReportResponse(
        reportDate,
        smallCapacity,
        largeCapacity,
        completedStays.size(),
        grossRevenue,
        totalRescheduleFee,
        totalDiscount,
        netRevenue);
  }

  private KennelCapacityDto buildCapacityDto(LocalDate date, KennelType kennelType) {
    int used =
        Math.toIntExact(
            stayRepository.countByCheckInDateAndKennelTypeAndStatus(
                date, kennelType, StayStatus.BOOKED));
    int available = Math.max(0, MAX_DAILY_CAPACITY_PER_KENNEL - used);
    return new KennelCapacityDto(used, available, MAX_DAILY_CAPACITY_PER_KENNEL);
  }

  private Stay findStayOrThrow(Long id) {
    return stayRepository
        .findById(id)
        .orElseThrow(() -> new NotFoundException("Stay not found with id: " + id));
  }

  private static int calculateRescheduleFee(int totalPrice, long noticeDays) {
    if (noticeDays >= 3) {
      return 0;
    }
    if (noticeDays >= 1) {
      return (int) Math.round(totalPrice * 0.15d);
    }
    return (int) Math.round(totalPrice * 0.30d);
  }

  private void ensureDailyCapacityAvailable(LocalDate checkInDate, KennelType kennelType) {
    long bookedCount =
        stayRepository.countByCheckInDateAndKennelTypeAndStatus(
            checkInDate, kennelType, StayStatus.BOOKED);
    if (bookedCount >= MAX_DAILY_CAPACITY_PER_KENNEL) {
      throw new ConflictException(
          "Kennel capacity is full for "
              + kennelType
              + " on "
              + checkInDate
              + " (maximum "
              + MAX_DAILY_CAPACITY_PER_KENNEL
              + " BOOKED stays).");
    }
  }

  private static String requireNonBlank(String value, String fieldName) {
    if (value == null || value.isBlank()) {
      throw new BadRequestException(fieldName + " must not be blank.");
    }
    return value.trim();
  }

  private static String normalizeOptionalText(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  private static int parseValidNights(Object rawNights) {
    int nights;
    if (rawNights instanceof Integer integerVal) {
      nights = integerVal;
    } else if (rawNights instanceof Long longVal
        && longVal >= Integer.MIN_VALUE
        && longVal <= Integer.MAX_VALUE) {
      nights = longVal.intValue();
    } else {
      throw new BadRequestException(
          "nights must be an integer between " + MIN_NIGHTS + " and " + MAX_NIGHTS + ".");
    }

    if (nights < MIN_NIGHTS || nights > MAX_NIGHTS) {
      throw new BadRequestException(
          "nights must be an integer between " + MIN_NIGHTS + " and " + MAX_NIGHTS + ".");
    }
    return nights;
  }
}

