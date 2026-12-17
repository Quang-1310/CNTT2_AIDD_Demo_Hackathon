package com.pawcare.dto;

import java.time.LocalDate;

public record DailyReportResponse(
    LocalDate date,
    KennelCapacityDto smallCapacity,
    KennelCapacityDto largeCapacity,
    int completedCount,
    int grossRevenue,
    int totalRescheduleFee,
    int totalDiscount,
    int netRevenue) {}

