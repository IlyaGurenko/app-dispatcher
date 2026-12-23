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
 * Асинхронный обработчик фоновой регистрации банковских счетов в таблице источников данных.
 */
@Service
class RegisterAccountAsyncWorker(
    private val datasourceRepository: DatasourceRepository,
    private val registerBatchRepository: RegisterBatchRepository,
    private val transactionTemplate: TransactionTemplate,
    private val meterRegistry: MeterRegistry
) {
    private val log = LoggerFactory.getLogger(RegisterAccountAsyncWorker::class.java)

    companion object {
        private const val REGISTRATIONS_METRIC = "itone_dispatcher_registrations_total"
    }

    /**
     * Асинхронно сохраняет или обновляет привязки счетов к источникам данных и переводит пачку в итоговый статус.
     */
    @Async
    fun processBatch(request: RegisterAccountRequestDto) {
        log.info("Started processing registration batch: batchUuid={}, targetsCount={}", request.batchUuid, request.targets.size)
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
            log.info("Completed registration batch: batchUuid={}", request.batchUuid)
        } catch (e: Exception) {
            log.error("Failed to process registration batch: batchUuid={}", request.batchUuid, e)
            transactionTemplate.executeWithoutResult {
                updateBatchStatus(request.batchUuid, "FAILED", e.message ?: e.javaClass.simpleName)
            }
            countRegistration("failed")
        }
    }

    /**
     * Увеличивает счетчик метрики фоновой обработки пачек с указанным результатом.
     */
    private fun countRegistration(result: String) {
        meterRegistry.counter(REGISTRATIONS_METRIC, "result", result).increment()
    }

    /**
     * Обновляет статус и сообщение об ошибке для указанной пачки регистрации в базе данных.
     */
    private fun updateBatchStatus(batchUuid: UUID, status: String, errorMessage: String?) {
        val batch = registerBatchRepository.findById(batchUuid).orElse(null)
        if (batch == null) {
            log.warn("Registration batch not found for status update: batchUuid={}, status={}", batchUuid, status)
            return
        }
        batch.status = status
        batch.errorMessage = errorMessage
        registerBatchRepository.save(batch)
    }
}