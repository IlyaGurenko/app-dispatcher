package ru.itone.illya4gurenko.dto.response

import java.util.UUID

/**
 * dto ответа проверки статуса регистрации пачки счетов
 */
data class CheckRegisterResponseDto(
    val batchUuid: UUID,
    val status: String,
    val errorMessage: String? = null
)