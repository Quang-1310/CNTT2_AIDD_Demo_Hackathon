package com.pawcare.entity;

import com.pawcare.exception.BadRequestException;

public enum KennelType {
  SMALL(200_000),
  LARGE(250_000);

  private final int pricePerNight;

  KennelType(int pricePerNight) {
    this.pricePerNight = pricePerNight;
  }

  public int getPricePerNight() {
    return pricePerNight;
  }

  public static KennelType parse(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new BadRequestException("kennelType is required and must be SMALL or LARGE.");
    }
    String normalized = raw.trim().toUpperCase();
    for (KennelType type : values()) {
      if (type.name().equals(normalized)) {
        return type;
      }
    }
    throw new BadRequestException("Invalid kennelType: " + raw + ". Allowed values: SMALL, LARGE.");
  }
}

