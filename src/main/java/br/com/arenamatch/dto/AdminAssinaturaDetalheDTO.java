package br.com.arenamatch.dto;

import br.com.arenamatch.enums.Perfil;
import br.com.arenamatch.enums.PlanoAssinatura;
import br.com.arenamatch.enums.StatusPagamento;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** Visão completa da cobrança de um usuário para o admin (ARENA-112/119). */
@Data
public class AdminAssinaturaDetalheDTO {
    private Long usuarioId;
    private String nome;
    private String email;
    private Perfil perfil;
    private PlanoAssinatura planoAssinatura;
    private StatusPagamento statusPagamento;
    private LocalDateTime dataExpiracao;
    private boolean pagamentoVigente;
    private boolean simuladorDisponivel;
    private List<Assinatura> assinaturas = new ArrayList<>();
    private List<CobrancaResumoDTO> cobrancas = new ArrayList<>();
    private List<Pagamento> pagamentos = new ArrayList<>();
    private List<Concessao> concessoes = new ArrayList<>();
    private List<Historico> historico = new ArrayList<>();

    @Data
    public static class Assinatura {
        private Long id;
        private String modalidade;
        private String origem;
        private String estado;
        private String contratoExterno;
        private LocalDateTime inicioEm;
        private LocalDateTime pagoAte;
        private LocalDateTime proximaCobrancaEm;
        private String motivoEncerramento;
        private LocalDateTime criadoEm;
    }

    @Data
    public static class Pagamento {
        private Long id;
        private Long cobrancaId;
        private String pagamentoExterno;
        private String meio;
        private BigDecimal valor;
        private String estado;
        private String estadoGateway;
        private String divergencia;
        private LocalDateTime aprovadoEm;
    }

    @Data
    public static class Concessao {
        private Long id;
        private String plano;
        private String origem;
        private LocalDateTime inicioEm;
        private LocalDateTime fimEm;
        private LocalDateTime revogadaEm;
        private String motivoRevogacao;
        private String motivo;
    }

    @Data
    public static class Historico {
        private LocalDateTime registradoEm;
        private String acao;
        private String origem;
        private String estadoAnterior;
        private String estadoNovo;
        private LocalDateTime acessoAteNovo;
        private String motivo;
    }
}
