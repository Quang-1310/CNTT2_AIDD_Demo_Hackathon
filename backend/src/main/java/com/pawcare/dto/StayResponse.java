package com.pawcare.dto;

import com.pawcare.entity.KennelType;
import com.pawcare.entity.Stay;
import com.pawcare.entity.StayStatus;
import java.time.LocalDate;

public record StayResponse(
    Long id,
    String petName,
    String ownerName,
    KennelType kennelType,
    LocalDate checkInDate,
    Integer nights,
    Integer totalPrice,
    Integer rescheduleCount,
    Integer totalFee,
    String loyaltyCode,
    Integer discount,
    Integer finalAmount,
    StayStatus status) {

  public static StayResponse from(Stay stay) {
    return new StayResponse(
        stay.getId(),
        stay.getPetName(),
        stay.getOwnerName(),
        stay.getKennelType(),
        stay.getCheckInDate(),
        stay.getNights(),
        stay.getTotalPrice(),
        stay.getRescheduleCount(),
        stay.getTotalFee(),
        stay.getLoyaltyCode(),
        stay.getDiscount(),
        stay.getFinalAmount(),
        stay.getStatus());
  }
}

