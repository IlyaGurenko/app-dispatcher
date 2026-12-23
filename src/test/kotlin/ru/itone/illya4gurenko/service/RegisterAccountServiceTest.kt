package ru.itone.illya4gurenko.service

import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.Spy
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpStatus
import ru.itone.illya4gurenko.dto.request.RegisterAccountRequestDto
import ru.itone.illya4gurenko.dto.request.RegisterTargetDto
import ru.itone.illya4gurenko.entity.AppDispatcherPermission
import ru.itone.illya4gurenko.entity.AppDispatcherRegisterBatch
import ru.itone.illya4gurenko.exception.DispatcherException
import ru.itone.illya4gurenko.repository.RegisterBatchRepository
import ru.itone.illya4gurenko.worker.RegisterAccountAsyncWorker
import tools.jackson.databind.ObjectMapper
import java.time.OffsetDateTime
import java.util.Optional
import java.util.UUID

/**
 * модульные тесты сервиса регистрации счетов
 */
@ExtendWith(MockitoExtension::class)
@DisplayName("Тесты RegisterAccountService")
class RegisterAccountServiceTest {

    @Mock
    private lateinit var authService: AuthService

    @Mock
    private lateinit var registerBatchRepository: RegisterBatchRepository

    @Mock
    private lateinit var registerAccountAsyncWorker: RegisterAccountAsyncWorker

    @Spy
    private var objectMapper: ObjectMapper = ObjectMapper()

    @Spy
    private var meterRegistry: MeterRegistry = SimpleMeterRegistry()

    @InjectMocks
    private lateinit var registerAccountService: RegisterAccountService

    private val batchUuid = UUID.randomUUID()

    private fun buildRequest() = RegisterAccountRequestDto(
        batchUuid = batchUuid,
        sourceSystem = "generate_files",
        createdAt = OffsetDateTime.now(),
        targets = listOf(
            RegisterTargetDto(
                jdbcUrl = "jdbc:postgresql://postgres:5432/itone_db",
                type = "POSTGRESQL",
                accounts = listOf("40817810099910004312", "40817810099910007788")
            )
        )
    )

    @Test
    @DisplayName("Успешная регистрация пачки сохраняет IN_PROGRESS, запускает воркер и возвращает ACCEPTED")
    fun testRegisterAccountSuccess() {
        val request = buildRequest()
        whenever(authService.authenticate("Basic abc", null, "generate_files"))
            .thenReturn(AppDispatcherPermission())
        whenever(registerBatchRepository.existsById(batchUuid)).thenReturn(false)
        whenever(registerBatchRepository.saveAndFlush(any<AppDispatcherRegisterBatch>()))
            .thenAnswer { it.arguments[0] as AppDispatcherRegisterBatch }

        val response = registerAccountService.registerAccount("Basic abc", null, request)

        assertEquals(batchUuid, response.batchUuid)
        assertEquals("ACCEPTED", response.status)
        verify(registerBatchRepository).saveAndFlush(any())
        verify(registerAccountAsyncWorker).processBatch(request)
        assertEquals(
            1.0,
            meterRegistry.get("itone_dispatcher_registrations_total").tag("result", "accepted").counter().count()
        )
    }

    @Test
    @DisplayName("Повторный batchUuid возвращает 409 Conflict с кодом DUPLICATE_BATCH_UUID")
    fun testRegisterAccountDuplicate() {
        val request = buildRequest()
        whenever(authService.authenticate("Basic abc", null, "generate_files"))
            .thenReturn(AppDispatcherPermission())
        whenever(registerBatchRepository.existsById(batchUuid)).thenReturn(true)

        val ex = assertThrows(DispatcherException::class.java) {
            registerAccountService.registerAccount("Basic abc", null, request)
        }

        assertEquals(HttpStatus.CONFLICT, ex.httpStatus)
        assertEquals("DUPLICATE_BATCH_UUID", ex.errorCode)
        verify(registerAccountAsyncWorker, never()).processBatch(any())
        assertEquals(
            1.0,
            meterRegistry.get("itone_dispatcher_registrations_total").tag("result", "duplicate").counter().count()
        )
    }

    @Test
    @DisplayName("Гонка вставки (DataIntegrityViolationException) возвращает 409 Conflict")
    fun testRegisterAccountConcurrentDuplicate() {
        val request = buildRequest()
        whenever(authService.authenticate("Basic abc", null, "generate_files"))
            .thenReturn(AppDispatcherPermission())
        whenever(registerBatchRepository.existsById(batchUuid)).thenReturn(false)
        whenever(registerBatchRepository.saveAndFlush(any<AppDispatcherRegisterBatch>()))
            .thenThrow(DataIntegrityViolationException("duplicate key"))

        val ex = assertThrows(DispatcherException::class.java) {
            registerAccountService.registerAccount("Basic abc", null, request)
        }

        assertEquals(HttpStatus.CONFLICT, ex.httpStatus)
        assertEquals("DUPLICATE_BATCH_UUID", ex.errorCode)
        verify(registerAccountAsyncWorker, never()).processBatch(any())
    }

    @Test
    @DisplayName("Проверка статуса существующей пачки возвращает её статус и сообщение об ошибке")
    fun testCheckRegisterFound() {
        val batch = AppDispatcherRegisterBatch().apply {
            batchUuid = this@RegisterAccountServiceTest.batchUuid
            sourceSystem = "generate_files"
            status = "FAILED"
            errorMessage = "Connection refused"
        }
        whenever(authService.authenticate("Basic abc", null, null))
            .thenReturn(AppDispatcherPermission())
        whenever(registerBatchRepository.findById(batchUuid)).thenReturn(Optional.of(batch))

        val response = registerAccountService.checkRegister("Basic abc", null, batchUuid)

        assertEquals(batchUuid, response.batchUuid)
        assertEquals("FAILED", response.status)
        assertEquals("Connection refused", response.errorMessage)
    }

    @Test
    @DisplayName("Проверка статуса несуществующей пачки возвращает 404 Not Found")
    fun testCheckRegisterNotFound() {
        whenever(authService.authenticate("Basic abc", null, null))
            .thenReturn(AppDispatcherPermission())
        whenever(registerBatchRepository.findById(batchUuid)).thenReturn(Optional.empty())

        val ex = assertThrows(DispatcherException::class.java) {
            registerAccountService.checkRegister("Basic abc", null, batchUuid)
        }

        assertEquals(HttpStatus.NOT_FOUND, ex.httpStatus)
        assertEquals("BATCH_NOT_FOUND", ex.errorCode)
        assertNull(ex.cause)
    }
}
