package ru.itone.illya4gurenko.controller

import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import ru.itone.illya4gurenko.dto.response.CheckRegisterResponseDto
import ru.itone.illya4gurenko.dto.response.RegisterAccountResponseDto
import ru.itone.illya4gurenko.exception.DispatcherException
import ru.itone.illya4gurenko.service.RegisterAccountService
import ru.itone.illya4gurenko.service.TransactionService
import java.util.UUID

/**
 * модульные тесты контроллера регистрации счетов
 */
@WebMvcTest(RegisterAccountController::class)
@DisplayName("Тесты RegisterAccountController")
class RegisterAccountControllerTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @MockitoBean
    private lateinit var registerAccountService: RegisterAccountService

    @MockitoBean
    private lateinit var transactionService: TransactionService

    private val testBatchUuid = UUID.randomUUID()

    @Test
    @DisplayName("Успешный приём пачки счетов на /register-account возвращает 200 OK и статус ACCEPTED")
    fun testRegisterAccountSuccess() {
        whenever(registerAccountService.registerAccount(anyOrNull(), anyOrNull(), any()))
            .thenReturn(RegisterAccountResponseDto(batchUuid = testBatchUuid, status = "ACCEPTED"))

        val jsonPayload = """
            {
                "batchUuid": "$testBatchUuid",
                "sourceSystem": "generate_files",
                "createdAt": "2026-12-03T16:31:00+01:00",
                "targets": [
                    {
                        "jdbcUrl": "jdbc:postgresql://postgres:5432/itone_db",
                        "type": "POSTGRESQL",
                        "accounts": ["40817810099910004312", "40817810099910007788"]
                    }
                ]
            }
        """.trimIndent()

        mockMvc.perform(
            post("/register-account")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", "Basic Z2VuZXJhdGVfZmlsZXM6MTIzNDU2Nzg=")
                .content(jsonPayload)
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.batchUuid").value(testBatchUuid.toString()))
            .andExpect(jsonPath("$.status").value("ACCEPTED"))
    }

    @Test
    @DisplayName("Пустой список targets в /register-account возвращает 400 Bad Request")
    fun testRegisterAccountValidationError() {
        val jsonPayload = """
            {
                "batchUuid": "$testBatchUuid",
                "sourceSystem": "generate_files",
                "createdAt": "2026-12-03T16:31:00+01:00",
                "targets": []
            }
        """.trimIndent()

        mockMvc.perform(
            post("/register-account")
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonPayload)
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
    }

    @Test
    @DisplayName("Дублирующийся batchUuid в /register-account возвращает 409 Conflict")
    fun testRegisterAccountDuplicateUuid() {
        whenever(registerAccountService.registerAccount(anyOrNull(), anyOrNull(), any()))
            .thenThrow(
                DispatcherException(
                    requestId = testBatchUuid.toString(),
                    errorCode = "DUPLICATE_BATCH_UUID",
                    message = "Пачка с batchUuid=$testBatchUuid уже зарегистрирована",
                    httpStatus = HttpStatus.CONFLICT
                )
            )

        val jsonPayload = """
            {
                "batchUuid": "$testBatchUuid",
                "sourceSystem": "generate_files",
                "createdAt": "2026-12-03T16:31:00+01:00",
                "targets": [
                    {
                        "jdbcUrl": "jdbc:postgresql://postgres:5432/itone_db",
                        "type": "POSTGRESQL",
                        "accounts": ["40817810099910004312"]
                    }
                ]
            }
        """.trimIndent()

        mockMvc.perform(
            post("/register-account")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", "Basic Z2VuZXJhdGVfZmlsZXM6MTIzNDU2Nzg=")
                .content(jsonPayload)
        )
            .andExpect(status().isConflict)
            .andExpect(jsonPath("$.error.code").value("DUPLICATE_BATCH_UUID"))
    }

    @Test
    @DisplayName("Проверка статуса пачки на /check-register/{uuid} возвращает 200 OK и COMPLETED")
    fun testCheckRegisterCompleted() {
        whenever(registerAccountService.checkRegister(anyOrNull(), anyOrNull(), any()))
            .thenReturn(
                CheckRegisterResponseDto(
                    batchUuid = testBatchUuid,
                    status = "COMPLETED",
                    errorMessage = null
                )
            )

        mockMvc.perform(
            get("/check-register/$testBatchUuid")
                .header("Authorization", "Basic Z2VuZXJhdGVfZmlsZXM6MTIzNDU2Nzg=")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.batchUuid").value(testBatchUuid.toString()))
            .andExpect(jsonPath("$.status").value("COMPLETED"))
            .andExpect(jsonPath("$.errorMessage").doesNotExist())
    }

    @Test
    @DisplayName("Несуществующая пачка в /check-register/{uuid} возвращает 404 Not Found")
    fun testCheckRegisterNotFound() {
        whenever(registerAccountService.checkRegister(anyOrNull(), anyOrNull(), any()))
            .thenThrow(
                DispatcherException(
                    requestId = testBatchUuid.toString(),
                    errorCode = "BATCH_NOT_FOUND",
                    message = "Пачка с batchUuid=$testBatchUuid не найдена",
                    httpStatus = HttpStatus.NOT_FOUND
                )
            )

        mockMvc.perform(
            get("/check-register/$testBatchUuid")
                .header("Authorization", "Basic Z2VuZXJhdGVfZmlsZXM6MTIzNDU2Nzg=")
        )
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.error.code").value("BATCH_NOT_FOUND"))
    }
}
