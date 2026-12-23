package ru.itone.illya4gurenko.exception

import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import ru.itone.illya4gurenko.dto.ErrorDto
import ru.itone.illya4gurenko.dto.request.RequestBodyDto
import ru.itone.illya4gurenko.dto.response.ResponseBodyDto
import ru.itone.illya4gurenko.service.TransactionService

/**
 * Глобальный обработчик исключений и ошибок валидации для REST-контроллеров сервиса.
 */
@RestControllerAdvice
class GlobalExceptionHandler(
    private val transactionService: TransactionService? = null
) {

    private val log = LoggerFactory.getLogger(GlobalExceptionHandler::class.java)

    companion object {
        private const val SYSTEM_ID = "APP_DISPATCHER"
    }

    /**
     * Обрабатывает ошибки валидации входящих DTO и при наличии requestId фиксирует ошибку в таблице транзакций.
     */
    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun handleValidationException(ex: MethodArgumentNotValidException): ResponseEntity<ResponseBodyDto> {
        val requestTarget = ex.bindingResult.target as? RequestBodyDto
        val requestId = requestTarget?.data?.requestId

        val fieldsMessage = ex.bindingResult.fieldErrors
            .joinToString("; ") { error -> "${error.field}: ${error.defaultMessage}" }

        log.warn("Request validation failed: requestId={}, details={}", requestId, fieldsMessage)

        val response = buildErrorResponse(
            requestId = requestId,
            code = "VALIDATION_ERROR",
            message = "Ошибка валидации полей: $fieldsMessage"
        )

        if (requestId != null) {
            try {
                transactionService?.recordError(
                    requestId = requestId,
                    errorCode = "VALIDATION_ERROR",
                    errorDesc = "Ошибка валидации: $fieldsMessage",
                    errorBody = response,
                    systemId = requestTarget.data.systemId,
                    reqBody = requestTarget
                )
            } catch (ignored: Exception) {
                log.debug("Failed to save transaction for invalid request: requestId={}, reason={}", requestId, ignored.message)
            }
        }

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response)
    }

    /**
     * Обрабатывает ошибки разбора некорректного JSON или отсутствующего тела HTTP-запроса.
     */
    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun handleNotReadableException(ex: HttpMessageNotReadableException): ResponseEntity<ResponseBodyDto> {
        log.warn("Failed to read request body: reason={}", ex.message)

        val response = buildErrorResponse(
            requestId = null,
            code = "INVALID_REQUEST_BODY",
            message = "Некорректный формат JSON или отсутствует тело запроса"
        )

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response)
    }

    /**
     * Обрабатывает бизнес-исключения сервиса диспетчера и формирует ответ с соответствующим HTTP-статусом.
     */
    @ExceptionHandler(DispatcherException::class)
    fun handleDispatcherException(ex: DispatcherException): ResponseEntity<ResponseBodyDto> {
        log.warn(
            "Dispatcher business error: requestId={}, code={}, message={}",
            ex.requestId, ex.errorCode, ex.message
        )

        val response = buildErrorResponse(
            requestId = ex.requestId,
            code = ex.errorCode,
            message = ex.message
        )

        return ResponseEntity.status(ex.httpStatus).body(response)
    }

    /**
     * Обрабатывает обращения к несуществующим эндпоинтам и возвращает статус 404 Not Found.
     */
    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException::class)
    fun handleNoResourceFound(ex: org.springframework.web.servlet.resource.NoResourceFoundException): ResponseEntity<ResponseBodyDto> {
        log.warn("Requested endpoint not found: path={}", ex.resourcePath)

        val response = buildErrorResponse(
            requestId = null,
            code = "NOT_FOUND",
            message = "Эндпоинт '${ex.resourcePath}' не найден"
        )
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(response)
    }

    /**
     * Обрабатывает все непредвиденные исключения и возвращает ответ со статусом 500 Internal Server Error.
     */
    @ExceptionHandler(Exception::class)
    fun handleUnexpectedException(ex: Exception): ResponseEntity<ResponseBodyDto> {
        log.error("Unexpected server error", ex)

        val response = buildErrorResponse(
            requestId = null,
            code = "INTERNAL_ERROR",
            message = "Внутренняя ошибка сервиса"
        )

        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response)
    }

    /**
     * Формирует стандартизированное тело ответа с описанием ошибки.
     */
    private fun buildErrorResponse(
        requestId: String?,
        code: String,
        message: String
    ): ResponseBodyDto = ResponseBodyDto(
        requestId = requestId,
        systemId = SYSTEM_ID,
        status = "error",
        error = ErrorDto(code = code, message = message),
        data = null
    )
}
