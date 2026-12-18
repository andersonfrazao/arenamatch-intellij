package br.com.arenamatch.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Relógio controlável (ARENA-112): os serviços da cobrança usam LocalDateTime.now(clock),
 * e os testes fixam o relógio para cobrir o 3º dia de tolerância, o 7º de arrependimento, o dia 31 e o 29/02.
 */
@Configuration
public class ClockConfig {

    public static final ZoneId FUSO_SAO_PAULO = ZoneId.of("America/Sao_Paulo");

    @Bean
    public Clock clock() {
        return Clock.system(FUSO_SAO_PAULO);
    }
}
