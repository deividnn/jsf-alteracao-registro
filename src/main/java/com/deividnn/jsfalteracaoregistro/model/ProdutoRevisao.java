package com.deividnn.jsfalteracaoregistro.model;

import java.io.Serial;
import java.io.Serializable;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.hibernate.envers.RevisionType;

/**
 * DTO imutável que representa uma revisão de auditoria de {@link Produto} retornada pelo Hibernate Envers,
 * contendo número da revisão, data/hora exata, tipo de operação e snapshot dos dados do produto.
 */
public class ProdutoRevisao implements Serializable {

    /** Versão de serialização para compatibilidade com beans {@code @ViewScoped}. */
    @Serial
    private static final long serialVersionUID = 1L;

    /** Número sequencial da revisão gerado pelo Hibernate Envers ({@code revinfo.rev}). */
    private final int revisao;

    /** Data e hora em que a revisão foi gravada ({@code revinfo.revtstmp}). */
    private final LocalDateTime dataHora;

    /** Descrição amigável do tipo de operação Envers (Inclusão, Alteração ou Exclusão). */
    private final String tipoOperacao;

    /** Identificador do produto auditado. */
    private final int idProduto;

    /** Descrição do produto registrada naquela revisão. */
    private final String descricao;

    /** Snapshot textual do produto naquela revisão. */
    private final String dados;

    /**
     * Constrói uma visão de revisão de auditoria a partir dos dados fornecidos pelo Hibernate Envers.
     *
     * @param revisao      número da revisão Envers
     * @param dataHora     data e hora da revisão
     * @param tipoOperacao tipo da operação traduzido para exibição
     * @param idProduto    identificador do produto
     * @param descricao    descrição do produto naquela revisão
     * @param dados        representação textual do produto naquela revisão
     */
    public ProdutoRevisao(
            int revisao,
            LocalDateTime dataHora,
            String tipoOperacao,
            int idProduto,
            String descricao,
            String dados) {
        this.revisao = revisao;
        this.dataHora = dataHora;
        this.tipoOperacao = tipoOperacao;
        this.idProduto = idProduto;
        this.descricao = descricao;
        this.dados = dados;
    }

    /**
     * Converte o timestamp em milissegundos (epoch) da tabela {@code revinfo} em {@link LocalDateTime}
     * usando o fuso horário padrão da JVM.
     *
     * @param timestampMillis epoch em milissegundos gravado pelo Envers
     * @return data e hora local correspondente
     */
    public static LocalDateTime converterTimestamp(long timestampMillis) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(timestampMillis), ZoneId.systemDefault());
    }

    /**
     * Traduz o enum {@link RevisionType} do Hibernate Envers para rótulo legível em português.
     *
     * @param revisionType tipo da revisão Envers
     * @return rótulo amigável da operação
     */
    public static String traduzirTipoRevisao(RevisionType revisionType) {
        if (revisionType == null) {
            return "Desconhecida";
        }
        return switch (revisionType) {
            case ADD -> "Inclusão";
            case MOD -> "Alteração";
            case DEL -> "Exclusão";
        };
    }

    /**
     * Retorna o número sequencial da revisão.
     *
     * @return número da revisão
     */
    public int getRevisao() {
        return revisao;
    }

    /**
     * Retorna a data e hora em que a revisão foi gravada.
     *
     * @return data e hora da revisão
     */
    public LocalDateTime getDataHora() {
        return dataHora;
    }

    /**
     * Retorna a data e hora da revisão formatada em {@code dd/MM/yyyy HH:mm:ss}.
     *
     * @return data e hora formatada ou string vazia se nula
     */
    public String getDataHoraFormatada() {
        return dataHora != null ? dataHora.format(Produto.DATA_HORA_FORMATTER) : "";
    }

    /**
     * Retorna o tipo de operação auditada (Inclusão, Alteração ou Exclusão).
     *
     * @return tipo de operação
     */
    public String getTipoOperacao() {
        return tipoOperacao;
    }

    /**
     * Retorna o identificador do produto auditado.
     *
     * @return identificador do produto
     */
    public int getIdProduto() {
        return idProduto;
    }

    /**
     * Retorna a descrição do produto naquela revisão.
     *
     * @return descrição do produto
     */
    public String getDescricao() {
        return descricao;
    }

    /**
     * Retorna o snapshot textual do produto naquela revisão.
     *
     * @return dados textuais do snapshot
     */
    public String getDados() {
        return dados;
    }
}
