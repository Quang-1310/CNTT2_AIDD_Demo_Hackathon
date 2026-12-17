package com.pawcare.entity;

import com.pawcare.exception.BadRequestException;

public enum StayStatus {
  BOOKED,
  CANCELLED,
  COMPLETED;

  public static StayStatus parse(String raw) {
    String normalized = raw.trim().toUpperCase();
    for (StayStatus status : values()) {
      if (status.name().equals(normalized)) {
        return status;
      }
    }
    throw new BadRequestException(
        "Invalid status: " + raw + ". Allowed values: BOOKED, CANCELLED, COMPLETED.");
  }
}

