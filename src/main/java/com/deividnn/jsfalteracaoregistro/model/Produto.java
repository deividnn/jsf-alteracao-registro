package com.deividnn.jsfalteracaoregistro.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import org.hibernate.envers.Audited;

/**
 * Entidade JPA auditada automaticamente pelo Hibernate Envers ({@link Audited}),
 * representando um produto cadastrado na tabela {@code produto} com timestamps de criação e atualização.
 */
@Entity
@Audited
@Table(name = "produto")
public class Produto implements Serializable {

    /** Versão de serialização da entidade para suporte a escopos JSF/CDI. */
    @Serial
    private static final long serialVersionUID = 1L;

    /** Formato padrão brasileiro de data e hora exibido na interface. */
    public static final DateTimeFormatter DATA_HORA_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");

    /** Identificador único gerado automaticamente pela coluna identity do banco. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private int id;

    /** Descrição textual única e obrigatória do produto (até 100 caracteres). */
    @Column(name = "descricao", nullable = false, unique = true, length = 100)
    private String descricao;

    /** Data e hora em que o produto foi criado pela primeira vez (imutável após inserção). */
    @Column(name = "data_criacao", nullable = false, updatable = false)
    private LocalDateTime dataCriacao;

    /** Data e hora da última alteração registrada no produto. */
    @Column(name = "data_atualizacao", nullable = false)
    private LocalDateTime dataAtualizacao;

    /**
     * Construtor padrão exigido pelo Hibernate / Jakarta Persistence.
     */
    public Produto() {
    }

    /**
     * Construtor de conveniência para instanciar um produto com identificador e descrição.
     *
     * @param id        identificador do produto (0 para novo registro)
     * @param descricao descrição do produto
     */
    public Produto(int id, String descricao) {
        this.id = id;
        this.descricao = descricao;
    }

    /**
     * Construtor completo incluindo timestamps de criação e atualização.
     *
     * @param id              identificador do produto
     * @param descricao       descrição do produto
     * @param dataCriacao     data e hora de criação
     * @param dataAtualizacao data e hora da última atualização
     */
    public Produto(int id, String descricao, LocalDateTime dataCriacao, LocalDateTime dataAtualizacao) {
        this.id = id;
        this.descricao = descricao;
        this.dataCriacao = dataCriacao;
        this.dataAtualizacao = dataAtualizacao;
    }

    /**
     * Callback JPA executado antes da inserção inicial, preenchendo {@code dataCriacao} e {@code dataAtualizacao}.
     */
    @PrePersist
    public void preencherDatasCriacao() {
        LocalDateTime agora = LocalDateTime.now();
        if (this.dataCriacao == null) {
            this.dataCriacao = agora;
        }
        this.dataAtualizacao = agora;
    }

    /**
     * Callback JPA executado antes de cada atualização, renovando {@code dataAtualizacao}.
     */
    @PreUpdate
    public void atualizarDataModificacao() {
        this.dataAtualizacao = LocalDateTime.now();
    }

    /**
     * Retorna o identificador único do produto.
     *
     * @return identificador do produto
     */
    public int getId() {
        return id;
    }

    /**
     * Define o identificador único do produto.
     *
     * @param id identificador do produto
     */
    public void setId(int id) {
        this.id = id;
    }

    /**
     * Retorna a descrição do produto.
     *
     * @return descrição do produto
     */
    public String getDescricao() {
        return descricao;
    }

    /**
     * Define a descrição do produto.
     *
     * @param descricao descrição do produto
     */
    public void setDescricao(String descricao) {
        this.descricao = descricao;
    }

    /**
     * Retorna a data e hora de criação do produto.
     *
     * @return data e hora de criação
     */
    public LocalDateTime getDataCriacao() {
        return dataCriacao;
    }

    /**
     * Define a data e hora de criação do produto.
     *
     * @param dataCriacao data e hora de criação
     */
    public void setDataCriacao(LocalDateTime dataCriacao) {
        this.dataCriacao = dataCriacao;
    }

    /**
     * Retorna a data e hora da última atualização do produto.
     *
     * @return data e hora da última atualização
     */
    public LocalDateTime getDataAtualizacao() {
        return dataAtualizacao;
    }

    /**
     * Define a data e hora da última atualização do produto.
     *
     * @param dataAtualizacao data e hora da última atualização
     */
    public void setDataAtualizacao(LocalDateTime dataAtualizacao) {
        this.dataAtualizacao = dataAtualizacao;
    }

    /**
     * Retorna a data de criação formatada em {@code dd/MM/yyyy HH:mm:ss} para exibição na UI.
     *
     * @return data de criação formatada ou string vazia se nula
     */
    public String getDataCriacaoFormatada() {
        return dataCriacao != null ? dataCriacao.format(DATA_HORA_FORMATTER) : "";
    }

    /**
     * Retorna a data de atualização formatada em {@code dd/MM/yyyy HH:mm:ss} para exibição na UI.
     *
     * @return data de atualização formatada ou string vazia se nula
     */
    public String getDataAtualizacaoFormatada() {
        return dataAtualizacao != null ? dataAtualizacao.format(DATA_HORA_FORMATTER) : "";
    }

    /**
     * Calcula o hash baseado no identificador da entidade.
     *
     * @return código hash do produto
     */
    @Override
    public int hashCode() {
        // Combina constante prima com o identificador para distribuição consistente em coleções.
        int hash = 5;
        hash = 97 * hash + this.id;
        return hash;
    }

    /**
     * Compara dois produtos pelo tipo exato da classe e pelo identificador.
     *
     * @param obj objeto a comparar
     * @return {@code true} se possuírem a mesma classe e o mesmo {@code id}
     */
    @Override
    public boolean equals(Object obj) {
        // Mesma referência em memória garante igualdade imediata.
        if (this == obj) {
            return true;
        }
        // Objeto nulo ou classe distinta não são iguais.
        if (obj == null || getClass() != obj.getClass()) {
            return false;
        }
        final Produto other = (Produto) obj;
        return this.id == other.id;
    }

    /**
     * Representação textual do produto contendo id e descrição.
     *
     * @return string formatada com dados do produto
     */
    @Override
    public String toString() {
        return "Produto{id=" + id + ", descricao=" + descricao + '}';
    }
}
