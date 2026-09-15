package com.jeongsantime

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.ConfigurationPropertiesScan
import org.springframework.boot.runApplication

@SpringBootApplication
@ConfigurationPropertiesScan
class JeongsantimeApplication

fun main(args: Array<String>) {
    runApplication<JeongsantimeApplication>(*args)
}
