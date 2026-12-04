package br.com.arenamatch.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import lombok.Data;
import br.com.arenamatch.enums.MandoPartida;
import br.com.arenamatch.enums.Modalidade;
import br.com.arenamatch.enums.OrigemPartida;

@Data
public class JogoRealizadoDTO {
    private Modalidade modalidade;

    private LocalDateTime dataHora;
    private String nomeMeuTime;
    private Integer golsMeuTime;
    private Integer golsAdversario;
    private String nomeAdversario;

    // ARENA-72: origem do jogo e, no Off-line, os dados gravados no registro (não mudam com o cadastro).
    private OrigemPartida origem = OrigemPartida.MATCH;
    private MandoPartida mando;
    private String nomeCampo;
    private String endereco;
    private BigDecimal valorTaxa;
    // ARENA-73: código do convite (registro próprio, adversário sem vínculo) e time que registrou (jogo vinculado).
    private String codigoConvite;
    private String registradoPor;
}
