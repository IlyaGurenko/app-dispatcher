package ru.itone.illya4gurenko.repository

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository
import ru.itone.illya4gurenko.entity.AppDispatcherDatasource
import java.util.UUID

/**
 * JPA-репозиторий для работы с таблицей привязок счетов к источникам данных.
 */
@Repository
interface DatasourceRepository : JpaRepository<AppDispatcherDatasource, UUID> {

    /**
     * Возвращает все записи источников данных для указанного набора номеров счетов.
     */
    fun findAllByAccountIn(accounts: Collection<String>): List<AppDispatcherDatasource>

    /**
     * Возвращает записи источников данных для указанных счетов с заданным статусом.
     */
    fun findAllByAccountInAndStatus(accounts: Collection<String>, status: String): List<AppDispatcherDatasource>
}
