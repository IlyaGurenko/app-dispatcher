package ru.itone.illya4gurenko.controller

import jakarta.validation.Valid
import org.springframework.http.HttpHeaders
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RestController
import ru.itone.illya4gurenko.dto.request.RegisterAccountRequestDto
import ru.itone.illya4gurenko.dto.response.CheckRegisterResponseDto
import ru.itone.illya4gurenko.dto.response.RegisterAccountResponseDto
import ru.itone.illya4gurenko.service.RegisterAccountService
import java.util.UUID

/**
 * REST-контроллер для асинхронной регистрации счетов и проверки статуса обработки пачки.
 */
@RestController
class RegisterAccountController(
    private val registerAccountService: RegisterAccountService
) {
    /**
     * Принимает пачку счетов на асинхронную регистрацию в таблице источников данных.
     */
    @PostMapping("/register-account")
    fun registerAccount(
        @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) authHeader: String?,
        @RequestHeader(value = "Basic", required = false) basicHeader: String?,
        @Valid @RequestBody request: RegisterAccountRequestDto
    ): ResponseEntity<RegisterAccountResponseDto> {
        return ResponseEntity.ok(registerAccountService.registerAccount(authHeader, basicHeader, request))
    }

    /**
     * Возвращает текущий статус асинхронной регистрации пачки счетов по ее идентификатору.
     */
    @GetMapping("/check-register/{uuid}")
    fun checkRegister(
        @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) authHeader: String?,
        @RequestHeader(value = "Basic", required = false) basicHeader: String?,
        @PathVariable uuid: UUID
    ): ResponseEntity<CheckRegisterResponseDto> {
        return ResponseEntity.ok(registerAccountService.checkRegister(authHeader, basicHeader, uuid))
    }
}