package ru.itone.illya4gurenko.dto.response

/**
 * DTO блока данных ответа со списком сгруппированных источников данных.
 */
data class ResponseDataDto(
    val datasource: List<ResponseDatasourceDto>
)
