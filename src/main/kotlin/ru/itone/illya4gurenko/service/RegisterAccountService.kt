package ru.itone.illya4gurenko.service

import io.micrometer.core.instrument.MeterRegistry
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
 * сервис приема и проверки статуса асинхронной регистрации счетов
 */
@Service
class RegisterAccountService(
    private val authService: AuthService,
    private val registerBatchRepository: RegisterBatchRepository,
    private val registerAccountAsyncWorker: RegisterAccountAsyncWorker,
    private val objectMapper: ObjectMapper,
    private val meterRegistry: MeterRegistry
) {
    companion object {
        private const val REGISTRATIONS_METRIC = "itone_dispatcher_registrations_total"
    }

    /**
     * прием пачки счетов на асинхронную регистрацию с проверкой прав и дублей
     */
    fun registerAccount(
        authHeader: String?,
        basicHeader: String?,
        request: RegisterAccountRequestDto
    ): RegisterAccountResponseDto {
        authService.authenticate(authHeader, basicHeader, request.sourceSystem)

        if (registerBatchRepository.existsById(request.batchUuid)) {
            countRegistration("duplicate")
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
            throw DispatcherException(
                requestId = request.batchUuid.toString(),
                errorCode = "DUPLICATE_BATCH_UUID",
                message = "Пачка с batchUuid=${request.batchUuid} уже зарегистрирована",
                httpStatus = HttpStatus.CONFLICT
            )
        }

        registerAccountAsyncWorker.processBatch(request)
        countRegistration("accepted")

        return RegisterAccountResponseDto(
            batchUuid = request.batchUuid,
            status = "ACCEPTED"
        )
    }

    /**
     * проверка текущего статуса регистрации пачки счетов по uuid
     */
    fun checkRegister(authHeader: String?, basicHeader: String?, uuid: UUID): CheckRegisterResponseDto {
        authService.authenticate(authHeader, basicHeader, null)

        val batch = registerBatchRepository.findById(uuid).orElseThrow {
            DispatcherException(
                requestId = uuid.toString(),
                errorCode = "BATCH_NOT_FOUND",
                message = "Пачка с batchUuid=$uuid не найдена",
                httpStatus = HttpStatus.NOT_FOUND
            )
        }

        return CheckRegisterResponseDto(
            batchUuid = uuid,
            status = batch.status ?: "IN_PROGRESS",
            errorMessage = batch.errorMessage
        )
    }

    /**
     * учитывает итог приема пачки: accepted/duplicate
     */
    private fun countRegistration(result: String) {
        meterRegistry.counter(REGISTRATIONS_METRIC, "result", result).increment()
    }
}