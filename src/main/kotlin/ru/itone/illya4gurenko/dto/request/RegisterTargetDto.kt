package ru.itone.illya4gurenko.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotEmpty

/**
 * DTO целевого JDBC-источника данных и привязанного к нему списка счетов для регистрации.
 */
data class RegisterTargetDto(
    @NotBlank val jdbcUrl: String,
    @NotBlank val type: String,
    @NotEmpty val accounts: List<String>
)