package ru.itone.illya4gurenko

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication
import org.springframework.scheduling.annotation.EnableAsync

/**
 * Главный класс конфигурации и запуска сервиса app-dispatcher.
 */
@SpringBootApplication
@EnableAsync
class AppDispatcherApplication

/**
 * Точка входа для запуска Spring Boot приложения app-dispatcher.
 */
fun main(args: Array<String>) {
	runApplication<AppDispatcherApplication>(*args)
}
