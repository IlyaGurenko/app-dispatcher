package ru.itone.illya4gurenko.dto

/**
 * DTO с кодом и текстовым описанием ошибки в ответе сервиса.
 */
data class ErrorDto(
    val code: String? = null,
    val message: String? = null
)
