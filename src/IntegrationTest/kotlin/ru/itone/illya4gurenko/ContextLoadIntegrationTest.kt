package ru.itone.illya4gurenko

import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.ApplicationContext

/**
 * интеграционный тест проверки поднятия контекста приложения
 */
@SpringBootTest
@DisplayName("Тесты интеграционной загрузки контекста приложения")
class ContextLoadIntegrationTest {

    @Autowired
    private lateinit var applicationContext: ApplicationContext

    @Test
    @DisplayName("Интеграционный контекст Spring Boot успешно загружается")
    fun contextLoads() {
        assertNotNull(applicationContext)
    }
}
