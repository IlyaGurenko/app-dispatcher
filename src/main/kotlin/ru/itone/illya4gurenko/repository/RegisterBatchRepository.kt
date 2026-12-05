package ru.itone.illya4gurenko.repository

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository
import ru.itone.illya4gurenko.entity.AppDispatcherRegisterBatch
import ru.itone.illya4gurenko.entity.AppDispatcherTrans
import java.util.UUID

/**
 * репозиторий для работы с пачками регистрации счетов
 */
@Repository
interface RegisterBatchRepository : JpaRepository<AppDispatcherRegisterBatch, UUID>