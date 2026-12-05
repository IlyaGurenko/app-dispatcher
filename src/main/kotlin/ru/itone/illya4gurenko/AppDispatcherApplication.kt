package ru.itone.illya4gurenko

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication
import org.springframework.scheduling.annotation.EnableAsync

/**
 * точка входа сервиса app-dispatcher
 */
@SpringBootApplication
@EnableAsync
class AppDispatcherApplication

fun main(args: Array<String>) {
	runApplication<AppDispatcherApplication>(*args)
}
