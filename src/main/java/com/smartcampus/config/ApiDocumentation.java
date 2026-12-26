package com.smartcampus.config;

import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Bean;
import org.springdoc.core.customizers.OpenApiCustomizer;

@Configuration
@SecurityScheme(name="Bearer", type=SecuritySchemeType.HTTP, scheme="bearer", bearerFormat="JWT")
public class ApiDocumentation {
  @Bean
  OpenApiCustomizer campusDocumentation() {
    return api -> {
      api.getInfo().title("SmartCampus").version("1.0");
      api.getPaths().forEach((path, item) -> {
        if (!java.util.Set.of("/api/health", "/api/auth/login", "/api/auth/register",
            "/api/auth/forgot-password", "/api/auth/reset-password").contains(path)) {
          item.readOperations().forEach(op -> op.addSecurityItem(
              new io.swagger.v3.oas.models.security.SecurityRequirement().addList("Bearer")));
        }
      });
    };
  }
}
