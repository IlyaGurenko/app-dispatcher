package ru.itone.illya4gurenko.exception

import org.springframework.http.HttpStatus

/**
 * Базовое исключение бизнес-логики сервиса диспетчера с кодом ошибки и HTTP-статусом.
 */
class DispatcherException(
    val requestId: String?,
    val errorCode: String,
    override val message: String,
    val httpStatus: HttpStatus
) : RuntimeException(message)
