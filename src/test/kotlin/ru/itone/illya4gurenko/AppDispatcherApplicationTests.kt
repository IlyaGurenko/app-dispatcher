package ru.itone.illya4gurenko

import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.SpringBootTest

@SpringBootTest
@DisplayName("Тесты загрузки контекста AppDispatcherApplication")
class AppDispatcherApplicationTests {

	@Test
	@DisplayName("Контекст Spring Boot успешно загружается")
	fun contextLoads() {
	}

}
