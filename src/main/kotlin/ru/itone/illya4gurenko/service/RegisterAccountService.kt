package ru.itone.illya4gurenko.service

import io.micrometer.core.instrument.MeterRegistry
import org.slf4j.LoggerFactory
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import ru.itone.illya4gurenko.dto.request.RegisterAccountRequestDto
import ru.itone.illya4gurenko.dto.response.CheckRegisterResponseDto
import ru.itone.illya4gurenko.dto.response.RegisterAccountResponseDto
import ru.itone.illya4gurenko.entity.AppDispatcherRegisterBatch
import ru.itone.illya4gurenko.exception.DispatcherException
import ru.itone.illya4gurenko.repository.RegisterBatchRepository
import ru.itone.illya4gurenko.worker.RegisterAccountAsyncWorker
import tools.jackson.databind.ObjectMapper
import java.util.UUID

/**
 * Сервис приема пачек на асинхронную регистрацию счетов и проверки их статуса.
 */
@Service
class RegisterAccountService(
    private val authService: AuthService,
    private val registerBatchRepository: RegisterBatchRepository,
    private val registerAccountAsyncWorker: RegisterAccountAsyncWorker,
    private val objectMapper: ObjectMapper,
    private val meterRegistry: MeterRegistry
) {
    private val log = LoggerFactory.getLogger(RegisterAccountService::class.java)

    companion object {
        private const val REGISTRATIONS_METRIC = "itone_dispatcher_registrations_total"
    }

    /**
     * Аутентифицирует вызывающую систему, проверяет уникальность пачки счетов,
     * сохраняет ее в статусе IN_PROGRESS и запускает фоновую обработку.
     */
    fun registerAccount(
        authHeader: String?,
        basicHeader: String?,
        request: RegisterAccountRequestDto
    ): RegisterAccountResponseDto {
        authService.authenticate(authHeader, basicHeader, request.sourceSystem)

        if (registerBatchRepository.existsById(request.batchUuid)) {
            countRegistration("duplicate")
            log.warn("Duplicate registration batch rejected: batchUuid={}, sourceSystem={}", request.batchUuid, request.sourceSystem)
            throw DispatcherException(
                requestId = request.batchUuid.toString(),
                errorCode = "DUPLICATE_BATCH_UUID",
                message = "Пачка с batchUuid=${request.batchUuid} уже зарегистрирована",
                httpStatus = HttpStatus.CONFLICT
            )
        }

        val newBatch = AppDispatcherRegisterBatch().apply {
            batchUuid = request.batchUuid
            sourceSystem = request.sourceSystem
            status = "IN_PROGRESS"
            reqData = objectMapper.writeValueAsString(request)
        }
        try {
            registerBatchRepository.saveAndFlush(newBatch)
        } catch (e: DataIntegrityViolationException) {
            countRegistration("duplicate")
            log.warn("Duplicate registration batch rejected on persist: batchUuid={}, sourceSystem={}", request.batchUuid, request.sourceSystem)
            throw DispatcherException(
                requestId = request.batchUuid.toString(),
                errorCode = "DUPLICATE_BATCH_UUID",
                message = "Пачка с batchUuid=${request.batchUuid} уже зарегистрирована",
                httpStatus = HttpStatus.CONFLICT
            )
        }

        registerAccountAsyncWorker.processBatch(request)
        countRegistration("accepted")
        log.info(
            "Accepted account registration batch: batchUuid={}, sourceSystem={}, targetsCount={}",
            request.batchUuid, request.sourceSystem, request.targets.size
        )

        return RegisterAccountResponseDto(
            batchUuid = request.batchUuid,
            status = "ACCEPTED"
        )
    }

    /**
     * Проверяет права доступа и возвращает текущий статус регистрации пачки счетов по ее UUID.
     */
    fun checkRegister(authHeader: String?, basicHeader: String?, uuid: UUID): CheckRegisterResponseDto {
        authService.authenticate(authHeader, basicHeader, null)

        val batch = registerBatchRepository.findById(uuid).orElseThrow {
            log.warn("Registration batch not found: batchUuid={}", uuid)
            DispatcherException(
                requestId = uuid.toString(),
                errorCode = "BATCH_NOT_FOUND",
                message = "Пачка с batchUuid=$uuid не найдена",
                httpStatus = HttpStatus.NOT_FOUND
            )
        }

        val status = batch.status ?: "IN_PROGRESS"
        log.debug("Checked registration batch status: batchUuid={}, status={}", uuid, status)

        return CheckRegisterResponseDto(
            batchUuid = uuid,
            status = status,
            errorMessage = batch.errorMessage
        )
    }

    /**
     * Увеличивает счетчик метрики приема пачек регистрации с указанным итоговым тегом.
     */
    private fun countRegistration(result: String) {
        meterRegistry.counter(REGISTRATIONS_METRIC, "result", result).increment()
    }
}