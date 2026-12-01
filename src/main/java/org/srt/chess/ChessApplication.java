package org.srt.chess;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@OpenAPIDefinition(info = @Info(title = "Chess API", version = "v2",
        description = "Chess games, solo or against a friend: the server checks every move (ADR 0010, ADR 0012, "
                + "ADR 0015). Everything but signing up and logging in needs login (ADR 0019): log in with "
                + "`POST /api/session`, and the session cookie goes along by itself. Every POST, PATCH and DELETE "
                + "needs the CSRF token, the value of the `XSRF-TOKEN` cookie in an `X-XSRF-TOKEN` header; Swagger UI "
                + "adds it by itself."))
@SecurityScheme(name = "playerToken", type = SecuritySchemeType.HTTP, scheme = "bearer",
        description = "The token a player got when they started or joined a friend game. Solo games need none.")
@SpringBootApplication
public class ChessApplication {

    static void main(String[] args) {
        SpringApplication.run(ChessApplication.class, args);
    }

}
