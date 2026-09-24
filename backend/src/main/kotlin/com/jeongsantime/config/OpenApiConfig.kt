package com.jeongsantime.config

import io.swagger.v3.oas.models.Components
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.info.Info
import io.swagger.v3.oas.models.security.SecurityRequirement
import io.swagger.v3.oas.models.security.SecurityScheme
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/**
 * Swagger UI (/docs) 설정.
 * 오른쪽 위 Authorize 버튼에 POST /api/auth/anonymous 로 받은 token 을 넣으면
 * 이후 요청에 Authorization: Bearer <token> 이 붙는다.
 */
@Configuration
class OpenApiConfig {
    @Bean
    fun openApi(): OpenAPI = OpenAPI()
        .info(Info().title("정산타임 API").version("v0.1").description("여행·모임 정산 앱 백엔드. 인증: POST /api/auth/anonymous → token 을 Authorize 에 입력"))
        .components(Components().addSecuritySchemes(BEARER, SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
        .addSecurityItem(SecurityRequirement().addList(BEARER))

    companion object {
        const val BEARER = "bearer"
    }
}
