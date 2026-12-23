package ru.itone.illya4gurenko.controller

import jakarta.validation.Valid
import org.slf4j.LoggerFactory
import org.springframework.http.HttpHeaders
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RestController
import ru.itone.illya4gurenko.dto.request.RequestBodyDto
import ru.itone.illya4gurenko.dto.response.ResponseBodyDto
import ru.itone.illya4gurenko.service.DispatcherService

/**
 * REST-контроллер для маршрутизации и получения источников данных по списку банковских счетов.
 */
@RestController
class DispatcherController(private val dispatcherService: DispatcherService) {

    private val log = LoggerFactory.getLogger(DispatcherController::class.java)

    /**
     * Тестовый эндпоинт для записи сообщения уровня ERROR в журнал и проверки сбора логов.
     */
    @GetMapping("/test-error")
    fun testError(): ResponseEntity<String> {
        log.error("Hello world")
        return ResponseEntity.ok("Logged error: Hello world")
    }

    /**
     * Принимает запрос на поиск целевых JDBC-источников данных по переданному списку счетов.
     */
    @PostMapping("/get-datasource-by-account", "/get-datasoure-by-account")
    fun getDatasourceByAccount(
        @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) authHeader: String?,
        @RequestHeader(value = "Basic", required = false) basicHeader: String?,
        @Valid @RequestBody request: RequestBodyDto
    ): ResponseEntity<ResponseBodyDto> {
        val response = dispatcherService.processRequest(authHeader, basicHeader, request)
        return ResponseEntity.ok(response)
    }
}
