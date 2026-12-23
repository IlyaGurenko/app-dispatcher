package ru.itone.illya4gurenko.dto.request

import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.NotNull
import java.time.OffsetDateTime
import java.util.UUID

/**
 * DTO входящего запроса на асинхронную регистрацию пачки банковских счетов.
 */
data class RegisterAccountRequestDto(
    @NotNull val batchUuid: UUID,
    @NotBlank val sourceSystem: String,
    @NotNull val createdAt: OffsetDateTime,
    @NotEmpty @Valid val targets: List<RegisterTargetDto>
)