package com.nutricoach.payments.dto;

import java.util.UUID;

/** Without {@code repeatMonths} it is paid once. */
public record PackageResponse(UUID id, String name, long amountPaise, Integer repeatMonths) {}
