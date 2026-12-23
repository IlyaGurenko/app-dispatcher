package ru.itone.illya4gurenko.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.UpdateTimestamp
import java.time.ZonedDateTime
import java.util.UUID

/**
 * JPA-сущность таблицы учета пачек асинхронной регистрации счетов и их статусов.
 */
@Entity
@Table(name = "APP_DISPATCHER_REGISTER_BATCH", schema = "ACC_APP_DISPATCHER")
class AppDispatcherRegisterBatch {
    @Id
    @Column(name = "BATCH_UUID", nullable = false)
    var batchUuid: UUID? = null

    @Column(name = "SOURCE_SYSTEM", length = 64, nullable = false)
    var sourceSystem: String? = null

    @Column(name = "STATUS", length = 20, nullable = false)
    var status: String? = null

    @Column(name = "ERROR_MESSAGE", columnDefinition = "TEXT")
    var errorMessage: String? = null

    @Column(name = "REQ_DATA", columnDefinition = "TEXT")
    var reqData: String? = null

    @CreationTimestamp
    @Column(name = "INS_TS", updatable = false)
    var insTs: ZonedDateTime? = null

    @UpdateTimestamp
    @Column(name = "UPD_TS")
    var updTs: ZonedDateTime? = null
}
