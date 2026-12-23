package ru.itone.illya4gurenko.dto.response

import ru.itone.illya4gurenko.dto.ErrorDto

/**
 * Корневой DTO ответа сервиса диспетчера с результатом маршрутизации или описанием ошибки.
 */
data class ResponseBodyDto(
    val requestId: String? = null,
    val systemId: String = "APP_DISPATCHER",
    val status: String,
    val error: ErrorDto? = null,
    val data: ResponseDataDto? = null
)
