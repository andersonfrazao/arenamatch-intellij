package br.com.arenamatch.dto;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

@Data
public class PaginaNotasFiscaisDTO {
    private List<NotaFiscalResumoDTO> itens = new ArrayList<>();
    private long total;
    private int pagina;
    private int tamanho;
}
