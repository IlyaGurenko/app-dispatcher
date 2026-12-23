package ru.itone.illya4gurenko.service

import io.micrometer.core.instrument.MeterRegistry
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import ru.itone.illya4gurenko.dto.ErrorDto
import ru.itone.illya4gurenko.dto.request.RequestBodyDto
import ru.itone.illya4gurenko.dto.response.ResponseBodyDto
import ru.itone.illya4gurenko.dto.response.ResponseDataDto
import ru.itone.illya4gurenko.dto.response.ResponseDatasourceDto
import ru.itone.illya4gurenko.exception.DispatcherException
import ru.itone.illya4gurenko.repository.DatasourceRepository

/**
 * Сервис координации запросов маршрутизации и поиска JDBC-источников данных по банковским счетам.
 */
@Service
class DispatcherService(
    private val authService: AuthService,
    private val transactionService: TransactionService,
    private val datasourceRepository: DatasourceRepository,
    private val meterRegistry: MeterRegistry
) {
    private val log = LoggerFactory.getLogger(DispatcherService::class.java)

    companion object {
        private const val SYSTEM_ID = "APP_DISPATCHER"
        private const val ROUTES_METRIC = "itone_dispatcher_routes_total"
    }

    /**
     * Выполняет полный цикл обработки запроса поиска источников данных:
     * проверяет входные данные, аутентифицирует систему, группирует счета по JDBC URL и сохраняет аудит транзакции.
     */
    fun processRequest(
        authHeader: String?,
        basicHeader: String?,
        request: RequestBodyDto
    ): ResponseBodyDto {
        val requestData = request.data ?: throw DispatcherException(
            requestId = null,
            errorCode = "VALIDATION_ERROR",
            message = "Поле data обязательно",
            httpStatus = HttpStatus.BAD_REQUEST
        )

        val requestId = requestData.requestId ?: throw DispatcherException(
            requestId = null,
            errorCode = "VALIDATION_ERROR",
            message = "Поле requestId обязательно",
            httpStatus = HttpStatus.BAD_REQUEST
        )

        val systemId = requestData.systemId ?: "UNKNOWN"
        val requestedAccounts = requestData.account?.filterNotNull() ?: emptyList()

        log.debug("Processing datasource lookup request: requestId={}, systemId={}, accountsCount={}", requestId, systemId, requestedAccounts.size)

        // Фиксация начальной записи транзакции в БД.
        transactionService.createTransaction(requestId, systemId, request)

        try {
            // Проверка прав вызывающей системы.
            authService.authenticate(authHeader, basicHeader, systemId)

            // Запрос активных источников данных по списку счетов.
            val activeDatasources = datasourceRepository.findAllByAccountInAndStatus(requestedAccounts.toSet(), "ACTIVE")

            val accountToUrl = activeDatasources
                .filter { !it.jdbcUrl.isNullOrBlank() && !it.account.isNullOrBlank() }
                .associate { it.account!!.trim() to it.jdbcUrl!!.trim() }

            val urlToAccounts = linkedMapOf<String, MutableList<String>>()
            val unmappedAccounts = mutableListOf<String>()

            // Группировка счетов по jdbc_url с сохранением исходного порядка.
            for (acc in requestedAccounts.distinct()) {
                val url = accountToUrl[acc]
                if (url != null) {
                    urlToAccounts.computeIfAbsent(url) { mutableListOf() }.add(acc)
                } else {
                    unmappedAccounts.add(acc)
                }
            }

            val datasourceList = mutableListOf<ResponseDatasourceDto>()
            for ((url, accList) in urlToAccounts) {
                datasourceList.add(ResponseDatasourceDto(jdbcUrl = url, account = accList))
            }
            if (unmappedAccounts.isNotEmpty()) {
                // Если для счета не найден jdbc_url, отдаем пустой URL.
                datasourceList.add(ResponseDatasourceDto(jdbcUrl = "", account = unmappedAccounts))
            }

            // Формирование успешного ответа.
            val response = ResponseBodyDto(
                requestId = requestId,
                systemId = SYSTEM_ID,
                status = "Success",
                error = null,
                data = ResponseDataDto(datasource = datasourceList)
            )

            // Сохранение успешного ответа в транзакционную таблицу.
            transactionService.recordSuccess(requestId, response)

            meterRegistry.counter(ROUTES_METRIC, "found", accountToUrl.isNotEmpty().toString()).increment()
            log.info(
                "Processed datasource lookup request: requestId={}, systemId={}, matchedAccounts={}, unmappedAccounts={}",
                requestId, systemId, accountToUrl.size, unmappedAccounts.size
            )

            return response

        } catch (ex: DispatcherException) {
            // Фиксация бизнес-ошибки в транзакционной таблице.
            log.warn("Request rejected: requestId={}, code={}, message={}", requestId, ex.errorCode, ex.message)
            val errorResponse = ResponseBodyDto(
                requestId = requestId,
                systemId = SYSTEM_ID,
                status = "error",
                error = ErrorDto(code = ex.errorCode, message = ex.message),
                data = null
            )
            transactionService.recordError(
                requestId = requestId,
                errorCode = ex.errorCode,
                errorDesc = ex.message,
                errorBody = errorResponse,
                systemId = systemId,
                reqBody = request
            )
            throw ex

        } catch (ex: Exception) {
            // Фиксация внутренней ошибки в транзакционной таблице.
            log.error("Internal error while processing request: requestId={}", requestId, ex)
            val errorResponse = ResponseBodyDto(
                requestId = requestId,
                systemId = SYSTEM_ID,
                status = "error",
                error = ErrorDto(code = "INTERNAL_ERROR", message = "Внутренняя ошибка сервиса: ${ex.message}"),
                data = null
            )
            transactionService.recordError(
                requestId = requestId,
                errorCode = "INTERNAL_ERROR",
                errorDesc = ex.message ?: "Внутренняя ошибка",
                errorBody = errorResponse,
                systemId = systemId,
                reqBody = request
            )
            throw ex
        }
    }
}
