package br.com.arenamatch.dto;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

@Data
public class ResultadoImportacaoNotaDTO {
    private String mensagem;
    private List<String> avisos = new ArrayList<>();
    private NotaFiscalResumoDTO nota;
}
