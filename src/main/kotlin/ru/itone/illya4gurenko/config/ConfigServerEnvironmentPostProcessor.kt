package ru.itone.illya4gurenko.config

import org.slf4j.LoggerFactory
import org.springframework.boot.SpringApplication
import org.springframework.boot.env.EnvironmentPostProcessor
import org.springframework.core.env.ConfigurableEnvironment
import org.springframework.core.env.MapPropertySource
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * Загружает настройки из sys-config-server и добавляет их в Environment
 * с НИЗШИМ приоритетом: переменные окружения и локальные конфиги перекрывают значения из Git.
 *
 * Активация: SYS_CONFIG_ENABLED=true или задан SYS_CONFIG_SERVER_URL.
 * Отключение: SYS_CONFIG_ENABLED=false (поведение как до интеграции).
 */
class ConfigServerEnvironmentPostProcessor : EnvironmentPostProcessor {

    override fun postProcessEnvironment(environment: ConfigurableEnvironment, application: SpringApplication) {
        val explicitUrl = setting(environment, "SYS_CONFIG_SERVER_URL", null)
        val enabledByFlag = setting(environment, "SYS_CONFIG_ENABLED", "false").toBoolean()
        val enabled = !isFalse(setting(environment, "SYS_CONFIG_ENABLED", null)) &&
            (explicitUrl != null || enabledByFlag)

        if (!enabled) {
            log.info("sys-config-server disabled (SYS_CONFIG_ENABLED/SYS_CONFIG_SERVER_URL not set), using local configuration")
            return
        }

        val baseUrl = stripTrailingSlash(explicitUrl ?: DEFAULT_URL)
        val profile = setting(environment, "SYS_CONFIG_PROFILE", "docker")!!
        val app = setting(environment, "SYS_CONFIG_APPLICATION", APPLICATION)!!
        val retries = intSetting(environment, "SYS_CONFIG_RETRIES", 10)
        val delayMs = longSetting(environment, "SYS_CONFIG_RETRY_DELAY_MS", 3000)
        val failFast = !isFalse(setting(environment, "SYS_CONFIG_FAIL_FAST", "true"))

        val url = "$baseUrl/api/v1/config/$app/$profile"
        try {
            val properties = fetch(url, retries, delayMs)
            if (properties.isEmpty()) {
                log.warn("sys-config-server returned no properties for application '{}' profile '{}'", app, profile)
            } else {
                val source = MapPropertySource(PROPERTY_SOURCE_NAME, properties)
                // Приоритет: env > sys-config-server > локальные конфиги.
                if (environment.propertySources.contains("systemEnvironment")) {
                    environment.propertySources.addAfter("systemEnvironment", source)
                } else {
                    environment.propertySources.addFirst(source)
                }
                log.info(
                    "Loaded {} properties from {} (application={}, profile={})",
                    properties.size, url, app, profile
                )
            }
        } catch (e: Exception) {
            if (failFast) {
                throw IllegalStateException("Failed to load configuration from $url", e)
            }
            log.error("Failed to load configuration from $url. Continuing with local configuration", e)
        }
    }

    private fun fetch(url: String, retries: Int, delayMs: Long): Map<String, String> {
        var last: Exception? = null
        for (attempt in 1..retries) {
            try {
                return fetchOnce(url)
            } catch (e: Exception) {
                last = e
                log.warn("Attempt {}/{} to load config from {} failed: {}", attempt, retries, url, e.toString())
                if (attempt < retries && delayMs > 0) {
                    Thread.sleep(delayMs)
                }
            }
        }
        throw last ?: IllegalStateException("Failed to fetch config: $url")
    }

    private fun fetchOnce(url: String): Map<String, String> {
        val request = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(5))
            .GET()
            .build()
        val response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() != 200) {
            throw IllegalStateException("sys-config-server returned HTTP ${response.statusCode()}")
        }

        val root = ObjectMapper().readTree(response.body())
        val propertiesNode: JsonNode? = root.get("properties")
        val result = LinkedHashMap<String, String>()
        if (propertiesNode != null && propertiesNode.isObject) {
            propertiesNode.properties().forEach { (key, value) ->
                if (!value.isNull) {
                    result[key] = value.asString()
                }
            }
        }
        return result
    }

    private fun isFalse(value: String?): Boolean = value != null && "false".equals(value.trim(), ignoreCase = true)

    private fun setting(environment: ConfigurableEnvironment, name: String, defaultValue: String?): String? {
        var value = System.getenv(name)
        if (value == null) {
            value = environment.getProperty(name)
        }
        return if (value.isNullOrBlank()) defaultValue else value.trim()
    }

    private fun intSetting(environment: ConfigurableEnvironment, name: String, defaultValue: Int): Int =
        setting(environment, name, null)?.toIntOrNull() ?: defaultValue

    private fun longSetting(environment: ConfigurableEnvironment, name: String, defaultValue: Long): Long =
        setting(environment, name, null)?.toLongOrNull() ?: defaultValue

    private fun stripTrailingSlash(value: String): String =
        if (value.endsWith("/")) value.substring(0, value.length - 1) else value

    companion object {
        private val log = LoggerFactory.getLogger(ConfigServerEnvironmentPostProcessor::class.java)
        private const val APPLICATION = "app-dispatcher"
        private const val PROPERTY_SOURCE_NAME = "sysConfigServer"
        private const val DEFAULT_URL = "http://sys-config-server:8080"
        private val HTTP_CLIENT: HttpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .build()
    }
}
