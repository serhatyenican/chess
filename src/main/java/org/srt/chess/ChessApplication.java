package org.srt.chess;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@OpenAPIDefinition(info = @Info(title = "Chess API", version = "v2",
        description = "Chess games, solo or against a friend: the server checks every move (ADR 0010, ADR 0012, "
                + "ADR 0015)."))
@SecurityScheme(name = "playerToken", type = SecuritySchemeType.HTTP, scheme = "bearer",
        description = "The token a player got when they started or joined a friend game. Solo games need none.")
@SpringBootApplication
public class ChessApplication {

    static void main(String[] args) {
        SpringApplication.run(ChessApplication.class, args);
    }

}
