package ru.itone.illya4gurenko.dto.response

import java.util.UUID

/**
 * DTO ответа о принятии пачки счетов в асинхронную обработку.
 */
data class RegisterAccountResponseDto(
    val batchUuid: UUID,
    val status: String // "ACCEPTED"
)