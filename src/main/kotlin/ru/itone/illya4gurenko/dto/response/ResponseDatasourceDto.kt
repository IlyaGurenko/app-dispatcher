package ru.itone.illya4gurenko.dto.response

import com.fasterxml.jackson.annotation.JsonProperty

/**
 * DTO сопоставления адреса JDBC-источника данных со списком привязанных к нему счетов.
 */
data class ResponseDatasourceDto(
    @JsonProperty("jdbc_url")
    val jdbcUrl: String? = null,
    val account: List<String>
)
