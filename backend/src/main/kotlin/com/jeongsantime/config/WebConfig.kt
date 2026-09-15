package com.jeongsantime.config

import com.jeongsantime.auth.AuthFilter
import com.jeongsantime.auth.TokenService
import org.springframework.boot.web.servlet.FilterRegistrationBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.servlet.config.annotation.CorsRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

@Configuration
class WebConfig(private val props: AppProperties) : WebMvcConfigurer {

    override fun addCorsMappings(registry: CorsRegistry) {
        registry.addMapping("/api/**")
            .allowedOrigins(*props.cors.origins.toTypedArray())
            .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
            .allowedHeaders("*")
            .exposedHeaders("Location")
            .allowCredentials(false)
            .maxAge(3600)
    }

    @Bean
    fun authFilterRegistration(tokens: TokenService): FilterRegistrationBean<AuthFilter> =
        FilterRegistrationBean(AuthFilter(tokens)).apply {
            addUrlPatterns("/api/*")
            order = 1
        }
}
