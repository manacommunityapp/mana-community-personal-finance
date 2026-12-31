package com.manacommunity.personalfinance;

import com.intuit.karate.junit5.Karate;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class PersonalFinanceKarateTest {

    @LocalServerPort
    private int port;

    @Value("${app.jwt.secret}")
    private String jwtSecret;

    @Karate.Test
    Karate personalFinanceApi() {
        SecretKey key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        String residentToken = Jwts.builder()
                .subject("pf_res@mana.test")
                .claim("uid", 201L)
                .claim("role", "MEMBER")
                .signWith(key)
                .compact();

        System.setProperty("karate.baseUrl", "http://localhost:" + port);
        System.setProperty("karate.residentToken", residentToken);
        return Karate.run("classpath:karate/personal-finance.feature");
    }
}
