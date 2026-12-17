package com.pawcare.dto;

import com.pawcare.entity.RescheduleLog;
import java.time.LocalDate;

public record RescheduleLogResponse(
    Long id,
    Long stayId,
    LocalDate oldCheckInDate,
    LocalDate newCheckInDate,
    Integer noticeDays,
    Integer fee,
    LocalDate performedAt) {

  public static RescheduleLogResponse from(RescheduleLog log) {
    return new RescheduleLogResponse(
        log.getId(),
        log.getStay().getId(),
        log.getOldCheckInDate(),
        log.getNewCheckInDate(),
        log.getNoticeDays(),
        log.getFee(),
        log.getPerformedAt());
  }
}

