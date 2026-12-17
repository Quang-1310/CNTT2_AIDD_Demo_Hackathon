package com.pawcare.util;

import com.pawcare.exception.BadRequestException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;

public final class DateUtils {

  private static final DateTimeFormatter STRICT_DATE_FORMATTER =
      DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);

  private DateUtils() {}

  public static LocalDate parseStrictDate(String raw, String fieldName) {
    if (raw == null || raw.isBlank()) {
      throw new BadRequestException(fieldName + " is required in YYYY-MM-DD format.");
    }
    try {
      return LocalDate.parse(raw.trim(), STRICT_DATE_FORMATTER);
    } catch (DateTimeParseException ex) {
      throw new BadRequestException(
          fieldName + " must be a valid calendar date in YYYY-MM-DD format.");
    }
  }
}

