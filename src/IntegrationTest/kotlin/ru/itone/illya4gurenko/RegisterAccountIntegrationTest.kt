package ru.itone.illya4gurenko

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import ru.itone.illya4gurenko.entity.AppDispatcherDatasource
import ru.itone.illya4gurenko.entity.AppDispatcherPermission
import ru.itone.illya4gurenko.repository.DatasourceRepository
import ru.itone.illya4gurenko.repository.PermissionRepository
import ru.itone.illya4gurenko.repository.RegisterBatchRepository
import java.util.Base64
import java.util.UUID

/**
 * сквозные интеграционные тесты регистрации счетов в app-dispatcher с бд h2
 */
@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("интеграционное тестирование регистрации счетов")
class RegisterAccountIntegrationTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var datasourceRepository: DatasourceRepository

    @Autowired
    private lateinit var permissionRepository: PermissionRepository

    @Autowired
    private lateinit var registerBatchRepository: RegisterBatchRepository

    private val passwordEncoder = BCryptPasswordEncoder()

    @BeforeEach
    fun setUp() {
        registerBatchRepository.deleteAll()
        datasourceRepository.deleteAll()
        permissionRepository.deleteAll()

        permissionRepository.save(
            AppDispatcherPermission().apply {
                login = "generate_files"
                passBcrypt = passwordEncoder.encode("12345678")
                permission = 1
            }
        )

        datasourceRepository.save(
            AppDispatcherDatasource().apply {
                account = "40817810099910004312"
                jdbcUrl = "jdbc:postgresql://old-host:5432/old_db"
                jdbcType = "POSTGRESQL"
                status = "BLOCK"
            }
        )
    }

    @Test
    @DisplayName("регистрация пачки, обновление/вставка счетов, дубль uuid и проверка статуса COMPLETED")
    fun testRegisterAndCheckStatusFlow() {
        val batchUuid = UUID.randomUUID()
        val basicAuth = "Basic " + Base64.getEncoder().encodeToString("generate_files:12345678".toByteArray())

        val jsonPayload = """
            {
                "batchUuid": "$batchUuid",
                "sourceSystem": "generate_files",
                "createdAt": "2026-12-03T16:31:00+01:00",
                "targets": [
                    {
                        "jdbcUrl": "jdbc:postgresql://postgres:5432/itone_db",
                        "type": "POSTGRESQL",
                        "accounts": [
                            "40817810099910004312",
                            "40817810099910007788"
                        ]
                    }
                ]
            }
        """.trimIndent()

        mockMvc.perform(
            post("/register-account")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", basicAuth)
                .content(jsonPayload)
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.batchUuid").value(batchUuid.toString()))
            .andExpect(jsonPath("$.status").value("ACCEPTED"))

        // повторный запрос с тем же batchUuid должен вернуть 409 CONFLICT
        mockMvc.perform(
            post("/register-account")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", basicAuth)
                .content(jsonPayload)
        )
            .andExpect(status().isConflict)
            .andExpect(jsonPath("$.error.code").value("DUPLICATE_BATCH_UUID"))

        // ждём завершения @Async-воркера
        var finalStatus: String? = null
        val deadline = System.currentTimeMillis() + 5000
        while (System.currentTimeMillis() < deadline) {
            val batch = registerBatchRepository.findById(batchUuid).orElse(null)
            if (batch != null && batch.status != "IN_PROGRESS") {
                finalStatus = batch.status
                break
            }
            Thread.sleep(50)
        }
        assertEquals("COMPLETED", finalStatus)

        mockMvc.perform(
            get("/check-register/$batchUuid")
                .header("Authorization", basicAuth)
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.batchUuid").value(batchUuid.toString()))
            .andExpect(jsonPath("$.status").value("COMPLETED"))

        val savedAccounts = datasourceRepository.findAllByAccountIn(
            listOf("40817810099910004312", "40817810099910007788")
        ).associateBy { it.account }

        assertEquals(2, savedAccounts.size)
        val updatedExisting = savedAccounts["40817810099910004312"]
        assertNotNull(updatedExisting)
        assertEquals("jdbc:postgresql://postgres:5432/itone_db", updatedExisting?.jdbcUrl)
        assertEquals("ACTIVE", updatedExisting?.status)

        val insertedNew = savedAccounts["40817810099910007788"]
        assertNotNull(insertedNew)
        assertEquals("POSTGRESQL", insertedNew?.jdbcType)
        assertEquals("ACTIVE", insertedNew?.status)
    }

    @Test
    @DisplayName("проверка несуществующего batchUuid возвращает 404 NOT_FOUND")
    fun testCheckUnknownBatchReturns404() {
        val unknownUuid = UUID.randomUUID()
        val basicAuth = "Basic " + Base64.getEncoder().encodeToString("generate_files:12345678".toByteArray())

        mockMvc.perform(
            get("/check-register/$unknownUuid")
                .header("Authorization", basicAuth)
        )
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.error.code").value("BATCH_NOT_FOUND"))
    }
}
