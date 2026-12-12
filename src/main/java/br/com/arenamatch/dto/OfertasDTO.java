package br.com.arenamatch.dto;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** Ofertas à venda (rota pública). vendaDisponivel considera a chave de venda e as contas piloto. */
@Data
public class OfertasDTO {
    private List<OfertaPlanoDTO> ofertas = new ArrayList<>();
    private boolean vendaDisponivel;
}
