package ru.itone.illya4gurenko.dto.response

import java.util.UUID

/**
 * DTO ответа проверки текущего статуса асинхронной регистрации пачки счетов.
 */
data class CheckRegisterResponseDto(
    val batchUuid: UUID,
    val status: String,
    val errorMessage: String? = null
)