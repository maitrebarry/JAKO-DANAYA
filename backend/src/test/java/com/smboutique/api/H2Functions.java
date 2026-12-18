package com.smboutique.api;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** PostgreSQL functions used by native queries but missing from H2 (see config/application.properties). */
public final class H2Functions {

    private H2Functions() {}

    public static LocalDate date(LocalDateTime value) {
        return value == null ? null : value.toLocalDate();
    }
}
