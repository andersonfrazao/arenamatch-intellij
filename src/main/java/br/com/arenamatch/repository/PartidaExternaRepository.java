package br.com.arenamatch.repository;

import br.com.arenamatch.entity.PartidaExterna;
import br.com.arenamatch.enums.Modalidade;
import jakarta.persistence.Tuple;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PartidaExternaRepository extends JpaRepository<PartidaExterna, Long> {
    Optional<PartidaExterna> findByTimeIdAndChaveSolicitacao(Long timeId, UUID chaveSolicitacao);
    Optional<PartidaExterna> findByIdAndTimeId(Long id, Long timeId);

    List<PartidaExterna> findByTimeIdAndDataHoraInicioBetweenOrderByDataHoraInicioAsc(
            Long timeId, LocalDateTime inicio, LocalDateTime fim);

    /** Próximos jogos ativos (a lista "Jogos marcados" não mostra os cancelados). */
    List<PartidaExterna> findByTimeIdAndCanceladaEmIsNullAndDataHoraInicioGreaterThanEqualOrderByDataHoraInicioAsc(
            Long timeId, LocalDateTime inicio);

    /** Ocupação do dia para desafios: jogo cancelado libera a data (ARENA-71). */
    boolean existsByTimeIdAndModalidadeAndCanceladaEmIsNullAndDataHoraInicioBetween(
            Long timeId, Modalidade modalidade, LocalDateTime inicio, LocalDateTime fim);

    @Query("""
            select count(p) > 0 from PartidaExterna p
            where p.time.id = :timeId and p.modalidade = :modalidade and p.canceladaEm is null
              and p.dataHoraInicio < :fim and p.dataHoraFim > :inicio
            """)
    boolean existeConflito(@Param("timeId") Long timeId, @Param("modalidade") Modalidade modalidade,
            @Param("inicio") LocalDateTime inicio, @Param("fim") LocalDateTime fim);

    /**
     * Jogos que contam no Meu Scout (ARENA-72), na visão do próprio time. O resumo e a lista usam esta mesma
     * fonte, para que cada jogo seja contado uma vez só.
     * <ul>
     *   <li>Match ({@code partida}): só placar CONFIRMADO, igual ao ranking oficial. A partida não guarda a taxa,
     *       então vale a taxa atual do cadastro do mandante (a mesma que a agenda mostra).</li>
     *   <li>Off-line ({@code partida_externa}): só com os dois gols informados e não cancelado. Adversário,
     *       mando, local e taxa são os gravados no registro, e não mudam com o cadastro do time. Exceção: jogo
     *       em que o time é mandante e o registro ficou sem campo ou sem taxa (cadastro vazio na época) usa o
     *       campo e a taxa atuais do cadastro, porque o mandante joga sempre no próprio campo.</li>
     * </ul>
     * A taxa é sempre paga pelo visitante ao mandante.
     */
    String JOGOS_DO_SCOUT = """
            SELECT 'MATCH' AS origem, p.id AS id, p.data_hora AS data_hora,
                   (p.id_mandante = :timeId) AS sou_mandante,
                   CASE WHEN p.id_mandante = :timeId THEN p.gols_mandante ELSE p.gols_visitante END AS gols_pro,
                   CASE WHEN p.id_mandante = :timeId THEN p.gols_visitante ELSE p.gols_mandante END AS gols_contra,
                   adv.nome AS nome_adversario, CAST(NULL AS VARCHAR) AS nome_campo,
                   CAST(NULL AS VARCHAR) AS endereco, CAST(mand.valor_taxa AS NUMERIC(12, 2)) AS valor_taxa
            FROM partida p
            JOIN time adv ON adv.id = CASE WHEN p.id_mandante = :timeId THEN p.id_visitante ELSE p.id_mandante END
            JOIN time mand ON mand.id = p.id_mandante
            WHERE :incluirMatch = TRUE
              AND (p.id_mandante = :timeId OR p.id_visitante = :timeId)
              AND p.modalidade = :modalidade AND p.status_placar = 'CONFIRMADO'
              AND p.data_hora < CURRENT_TIMESTAMP AND p.data_hora >= :desde
            UNION ALL
            SELECT 'MANUAL', e.id, e.data_hora_inicio,
                   (e.mando = 'MANDANTE'),
                   CASE WHEN e.mando = 'MANDANTE' THEN e.gols_mandante ELSE e.gols_visitante END,
                   CASE WHEN e.mando = 'MANDANTE' THEN e.gols_visitante ELSE e.gols_mandante END,
                   e.nome_adversario,
                   COALESCE(NULLIF(btrim(e.nome_campo), ''),
                            CASE WHEN e.mando = 'MANDANTE' THEN NULLIF(btrim(dono.nome_campo), '') END),
                   e.endereco,
                   COALESCE(e.valor_taxa,
                            CASE WHEN e.mando = 'MANDANTE' THEN CAST(dono.valor_taxa AS NUMERIC(12, 2)) END)
            FROM partida_externa e
            JOIN time dono ON dono.id = e.id_time
            WHERE :incluirManual = TRUE
              AND e.id_time = :timeId AND e.modalidade = :modalidade AND e.cancelada_em IS NULL
              AND e.gols_mandante IS NOT NULL AND e.gols_visitante IS NOT NULL
              AND e.data_hora_inicio >= :desde
            """;

    /** Totais do Meu Scout, uma linha por origem (MATCH e/ou MANUAL). */
    @Query(value = """
            SELECT j.origem AS origem, COUNT(*) AS jogos,
                   SUM(CASE WHEN j.gols_pro > j.gols_contra THEN 1 ELSE 0 END) AS vitorias,
                   SUM(CASE WHEN j.gols_pro = j.gols_contra THEN 1 ELSE 0 END) AS empates,
                   SUM(CASE WHEN j.gols_pro < j.gols_contra THEN 1 ELSE 0 END) AS derrotas,
                   SUM(j.gols_pro) AS gols_pro, SUM(j.gols_contra) AS gols_contra,
                   SUM(CASE WHEN j.sou_mandante THEN COALESCE(j.valor_taxa, 0)
                            ELSE -COALESCE(j.valor_taxa, 0) END) AS saldo_taxas
            FROM (""" + JOGOS_DO_SCOUT + """
            ) j
            GROUP BY j.origem
            """, nativeQuery = true)
    List<Tuple> resumirScout(@Param("timeId") Long timeId, @Param("modalidade") String modalidade,
            @Param("desde") LocalDateTime desde, @Param("incluirMatch") boolean incluirMatch,
            @Param("incluirManual") boolean incluirManual);

    /** Jogos do Meu Scout, do mais recente para o mais antigo. */
    @Query(value = """
            SELECT j.* FROM (""" + JOGOS_DO_SCOUT + """
            ) j
            ORDER BY j.data_hora DESC, j.origem, j.id DESC
            LIMIT :limite OFFSET :deslocamento
            """, nativeQuery = true)
    List<Tuple> listarJogosDoScout(@Param("timeId") Long timeId, @Param("modalidade") String modalidade,
            @Param("desde") LocalDateTime desde, @Param("incluirMatch") boolean incluirMatch,
            @Param("incluirManual") boolean incluirManual, @Param("limite") int limite,
            @Param("deslocamento") int deslocamento);
}
