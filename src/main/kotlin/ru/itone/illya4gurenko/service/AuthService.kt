package ru.itone.illya4gurenko.service

import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import ru.itone.illya4gurenko.entity.AppDispatcherPermission
import ru.itone.illya4gurenko.exception.DispatcherException
import ru.itone.illya4gurenko.repository.PermissionRepository
import java.nio.charset.StandardCharsets
import java.util.Base64

/**
 * Сервис аутентификации и проверки прав доступа вызывающих систем по схеме Basic Auth.
 */
@Service
class AuthService(
    private val permissionRepository: PermissionRepository,
    private val passwordEncoder: PasswordEncoder = BCryptPasswordEncoder()
) {
    private val log = LoggerFactory.getLogger(AuthService::class.java)

    /**
     * Проверяет учетные данные вызывающей системы из заголовка Basic Auth,
     * сверяет BCrypt-хеш пароля, активность разрешения и соответствие идентификатору системы.
     */
    fun authenticate(
        authHeader: String?,
        basicHeader: String?,
        expectedSystemId: String?
    ): AppDispatcherPermission {
        val rawHeader = selectAuthHeader(authHeader, basicHeader)
            ?: run {
                log.warn("Authentication failed: missing authorization header")
                throw DispatcherException(
                    requestId = null,
                    errorCode = "ACCESS_DENIED",
                    message = "Отсутствует заголовок авторизации (Authorization или Basic)",
                    httpStatus = HttpStatus.UNAUTHORIZED
                )
            }

        val (login, password) = parseCredentials(rawHeader)

        val permission = permissionRepository.findByLogin(login)
            ?: run {
                log.warn("Authentication failed: user not found, login={}", login)
                throw DispatcherException(
                    requestId = null,
                    errorCode = "ACCESS_DENIED",
                    message = "Неверный логин, пароль или отсутствует разрешение",
                    httpStatus = HttpStatus.FORBIDDEN
                )
            }

        val passBcrypt = permission.passBcrypt
        if (passBcrypt.isNullOrBlank() || !passwordEncoder.matches(password, passBcrypt)) {
            log.warn("Authentication failed: invalid password, login={}", login)
            throw DispatcherException(
                requestId = null,
                errorCode = "ACCESS_DENIED",
                message = "Неверный логин, пароль или отсутствует разрешение",
                httpStatus = HttpStatus.FORBIDDEN
            )
        }

        if (permission.permission?.toInt() != 1) {
            log.warn("Authentication failed: permission is not active, login={}, permission={}", login, permission.permission)
            throw DispatcherException(
                requestId = null,
                errorCode = "ACCESS_DENIED",
                message = "Неверный логин, пароль или отсутствует разрешение",
                httpStatus = HttpStatus.FORBIDDEN
            )
        }

        if (!expectedSystemId.isNullOrBlank() && !login.equals(expectedSystemId, ignoreCase = true)) {
            log.warn("Authentication failed: login does not match systemId, login={}, systemId={}", login, expectedSystemId)
            throw DispatcherException(
                requestId = null,
                errorCode = "ACCESS_DENIED",
                message = "Идентификатор системы '$expectedSystemId' не соответствует учетной записи '$login'",
                httpStatus = HttpStatus.FORBIDDEN
            )
        }

        log.debug("User authenticated: login={}", login)
        return permission
    }

    /**
     * Выбирает непустой заголовок авторизации, отдавая приоритет Authorization перед Basic.
     */
    private fun selectAuthHeader(authHeader: String?, basicHeader: String?): String? {
        val auth = authHeader?.trim()
        if (!auth.isNullOrBlank()) return auth
        val basic = basicHeader?.trim()
        if (!basic.isNullOrBlank()) return basic
        return null
    }

    /**
     * Декодирует Base64-строку заголовка авторизации и извлекает пару логин и пароль.
     */
    private fun parseCredentials(rawHeader: String): Pair<String, String> {
        val token = if (rawHeader.startsWith("Basic ", ignoreCase = true)) {
            rawHeader.substring(6).trim()
        } else {
            rawHeader.trim()
        }

        val decoded = try {
            String(Base64.getDecoder().decode(token), StandardCharsets.UTF_8)
        } catch (e: IllegalArgumentException) {
            log.warn("Authentication failed: invalid Base64 authorization header, reason={}", e.message)
            throw DispatcherException(
                requestId = null,
                errorCode = "ACCESS_DENIED",
                message = "Некорректный формат Base64 в заголовке авторизации",
                httpStatus = HttpStatus.UNAUTHORIZED
            )
        }

        val colonIndex = decoded.indexOf(':')
        if (colonIndex == -1) {
            log.warn("Authentication failed: authorization header missing ':' separator")
            throw DispatcherException(
                requestId = null,
                errorCode = "ACCESS_DENIED",
                message = "Некорректный формат учетных данных (ожидается login:password)",
                httpStatus = HttpStatus.UNAUTHORIZED
            )
        }

        val login = decoded.substring(0, colonIndex).trim()
        val password = decoded.substring(colonIndex + 1)
        return Pair(login, password)
    }
}
