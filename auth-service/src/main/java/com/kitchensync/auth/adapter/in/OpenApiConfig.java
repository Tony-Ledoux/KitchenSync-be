package com.kitchensync.auth.adapter.in;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityScheme;

/** OpenAPI-metadata: bearerAuth (JWT RS256) als security scheme. */
@OpenAPIDefinition(info = @Info(title = "KitchenSync auth-service", version = "0.0.1"))
@SecurityScheme(
    name = "bearerAuth",
    type = SecuritySchemeType.HTTP,
    scheme = "bearer",
    bearerFormat = "JWT",
    description =
        "RS256 bearer-token uit POST /auth/login. Vereist voor alle endpoints behalve"
            + " register/login/invite-accept.")
public class OpenApiConfig {}
