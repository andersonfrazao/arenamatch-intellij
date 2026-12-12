package br.com.arenamatch.dto;

import br.com.arenamatch.enums.AmbienteNfse;
import lombok.Data;

/** Topo da tela "Notas fiscais" (ARENA-110). */
@Data
public class ResumoNotasFiscaisDTO {
    private long aguardandoEmissao;
    private long aguardandoCancelamento;
    private long comErro;
    private boolean emissaoAutomatica;
    private boolean emissorConfigurado;
    private boolean emissorSimulado;
    private AmbienteNfse ambiente;
    private String certificadoSituacao;
}
