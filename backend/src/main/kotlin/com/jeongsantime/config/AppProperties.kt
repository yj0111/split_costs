package com.jeongsantime.config

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "app")
data class AppProperties(
    val jwt: Jwt,
    val cors: Cors,
    val invite: Invite,
) {
    data class Jwt(val secret: String, val ttlDays: Long)
    data class Cors(val origins: List<String>)
    data class Invite(val baseUrl: String)
}
