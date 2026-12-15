package ru.itone.illya4gurenko.worker

import io.micrometer.core.instrument.MeterRegistry
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import ru.itone.illya4gurenko.repository.DatasourceRepository
import ru.itone.illya4gurenko.repository.RegisterBatchRepository
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Async
import ru.itone.illya4gurenko.dto.request.RegisterAccountRequestDto
import ru.itone.illya4gurenko.entity.AppDispatcherDatasource
import java.util.UUID


/**
 * асинхронный воркер фоновой регистрации счетов в таблице источников данных
 */
@Service
class RegisterAccountAsyncWorker(
    private val datasourceRepository: DatasourceRepository,
    private val registerBatchRepository: RegisterBatchRepository,
    private val transactionTemplate: TransactionTemplate,
    private val meterRegistry: MeterRegistry
) {
    private val log = LoggerFactory.getLogger(javaClass)

    companion object {
        private const val REGISTRATIONS_METRIC = "itone_dispatcher_registrations_total"
    }

    /**
     * асинхронная обработка пачки: сохранение или обновление маршрутов счетов и смена статуса пачки
     */
    @Async
    fun processBatch(request: RegisterAccountRequestDto) {
        try {
            transactionTemplate.executeWithoutResult {
                for (target in request.targets) {
                    val distinctAccounts = target.accounts.distinct()
                    val existing = datasourceRepository.findAllByAccountIn(distinctAccounts)
                        .associateBy { it.account }

                    val entities = distinctAccounts.map { acc ->
                        (existing[acc] ?: AppDispatcherDatasource().apply { account = acc }).apply {
                            jdbcUrl = target.jdbcUrl
                            jdbcType = target.type
                            status = "ACTIVE"
                        }
                    }
                    datasourceRepository.saveAll(entities)
                }
                updateBatchStatus(request.batchUuid, "COMPLETED", null)
            }
            countRegistration("completed")
        } catch (e: Exception) {
            log.error("Failed to process register batchUuid={}", request.batchUuid, e)
            transactionTemplate.executeWithoutResult {
                updateBatchStatus(request.batchUuid, "FAILED", e.message ?: e.javaClass.simpleName)
            }
            countRegistration("failed")
        }
    }

    /**
     * учитывает итог фоновой регистрации пачки: completed/failed
     */
    private fun countRegistration(result: String) {
        meterRegistry.counter(REGISTRATIONS_METRIC, "result", result).increment()
    }

    /**
     * обновление финального статуса и сообщения об ошибке по пачке регистрации
     */
    private fun updateBatchStatus(batchUuid: UUID, status: String, errorMessage: String?) {
        val batch = registerBatchRepository.findById(batchUuid).orElse(null) ?: return
        batch.status = status
        batch.errorMessage = errorMessage
        registerBatchRepository.save(batch)
    }
}