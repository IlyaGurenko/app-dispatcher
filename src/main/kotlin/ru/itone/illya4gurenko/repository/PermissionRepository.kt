package ru.itone.illya4gurenko.repository

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository
import ru.itone.illya4gurenko.entity.AppDispatcherPermission
import java.util.UUID

/**
 * JPA-репозиторий для поиска учетных записей и прав доступа вызывающих систем.
 */
@Repository
interface PermissionRepository : JpaRepository<AppDispatcherPermission, UUID> {

    /**
     * Ищет запись с правами доступа вызывающей системы по логину.
     */
    fun findByLogin(login: String): AppDispatcherPermission?
}
