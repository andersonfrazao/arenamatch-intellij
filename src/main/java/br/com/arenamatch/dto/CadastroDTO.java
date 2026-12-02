package br.com.arenamatch.dto;

import lombok.Data;
import br.com.arenamatch.enums.Modalidade;
import java.util.ArrayList;
import java.util.List;

@Data
public class CadastroDTO {

    private String nomeResponsavel;
    private String cpf;
    private String celular;
    private String email;
    private String senha;

    private String nomeTime;
    private String cep;
    private String logradouro;
    private String numero;
    private String complemento;
    private String bairro;
    private String regiao;
    private String nomeCampo;
    private String cidade;
    private String uf;
    private String escudo;
    private Double latitude;
    private Double longitude;
    private Double valorTaxa;
    private Boolean mandoCampo; 
    private Boolean termosAceitos;
    /** Código do convite de um adversário (ARENA-73), vindo do link ou digitado no cadastro. Opcional. */
    private String codigoConvite;
    
    private List<DisponibilidadeDTO> disponibilidades = new ArrayList<>();
    private List<Modalidade> modalidades = new ArrayList<>();
}
