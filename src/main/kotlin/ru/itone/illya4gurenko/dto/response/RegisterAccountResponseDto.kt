package ru.itone.illya4gurenko.dto.response

import java.util.UUID

/**
 * dto ответа о принятии пачки счетов на регистрацию
 */
data class RegisterAccountResponseDto(
    val batchUuid: UUID,
    val status: String // "ACCEPTED"
)