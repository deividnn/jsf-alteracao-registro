package com.deividnn.jsfalteracaoregistro.repository;

import com.deividnn.jsfalteracaoregistro.config.HibernateUtil;
import com.deividnn.jsfalteracaoregistro.model.Produto;
import com.deividnn.jsfalteracaoregistro.model.ProdutoRevisao;
import jakarta.enterprise.context.ApplicationScoped;
import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;
import org.hibernate.envers.AuditReader;
import org.hibernate.envers.AuditReaderFactory;
import org.hibernate.envers.DefaultRevisionEntity;
import org.hibernate.envers.RevisionType;
import org.hibernate.envers.query.AuditEntity;

/**
 * Repositório CDI responsável pelas operações de persistência de {@link Produto} e consulta
 * ao histórico de revisões gerenciado automaticamente pelo Hibernate Envers.
 */
@ApplicationScoped
public class ProdutoRepository implements Serializable {

    /** Versão de serialização para compatibilidade com beans CDI/JSF. */
    @Serial
    private static final long serialVersionUID = 1L;

    /** Provedor da {@link SessionFactory}, permitindo injeção de mock em testes unitários. */
    private final transient Supplier<SessionFactory> sessionFactorySupplier;

    /** Provedor do {@link AuditReader} do Envers, permitindo mock isolado em testes unitários. */
    private final transient Function<Session, AuditReader> auditReaderProvider;

    /**
     * Construtor padrão utilizado pelo container CDI (Weld), delegando para {@link HibernateUtil} e {@link AuditReaderFactory}.
     */
    public ProdutoRepository() {
        this(HibernateUtil::getSessionFactory, AuditReaderFactory::get);
    }

    /**
     * Construtor alternativo para testes unitários com {@link SessionFactory} e {@link AuditReader} controlados.
     *
     * @param sessionFactorySupplier fornecedor da instância de {@link SessionFactory}
     * @param auditReaderProvider    fábrica de {@link AuditReader} a partir da sessão Hibernate
     */
    public ProdutoRepository(
            Supplier<SessionFactory> sessionFactorySupplier,
            Function<Session, AuditReader> auditReaderProvider) {
        this.sessionFactorySupplier = sessionFactorySupplier;
        this.auditReaderProvider = auditReaderProvider;
    }

    /**
     * Persiste (inclusão) ou atualiza (edição) um {@link Produto}.
     * O Hibernate Envers intercepta automaticamente o commit da transação e grava
     * a revisão correspondente em {@code revinfo} e {@code produto_aud} com timestamp.
     *
     * @param produto entidade de produto a ser salva ou atualizada
     * @return instância gerenciada/persistida do produto com {@code id} e datas preenchidos
     */
    public Produto salvar(Produto produto) {
        Transaction tx = null;
        // Abre uma nova sessão Hibernate e garante seu fechamento automático ao sair do bloco.
        try (Session session = obterSessionFactory().openSession()) {
            tx = session.beginTransaction();

            Produto produtoPersistido;
            // Se id == 0 trata-se de novo produto (persist); caso contrário atualiza com merge.
            if (produto.getId() == 0) {
                session.persist(produto);
                session.flush();
                produtoPersistido = produto;
            } else {
                produtoPersistido = session.merge(produto);
                session.flush();
            }

            // O commit dispara automaticamente os listeners do Hibernate Envers para gravar a revisão.
            tx.commit();
            return produtoPersistido;
        } catch (RuntimeException ex) {
            // Desfaz a transação se ainda estiver ativa para preservar consistência entre produto e auditoria.
            if (tx != null && tx.isActive()) {
                tx.rollback();
            }
            throw ex;
        }
    }

    /**
     * Lista todos os produtos cadastrados ordenados pelo identificador em ordem decrescente.
     *
     * @return lista de produtos ordenados do mais recente para o mais antigo
     */
    public List<Produto> listarTodos() {
        // Abre sessão de leitura com fechamento automático.
        try (Session session = obterSessionFactory().openSession()) {
            return session
                    .createSelectionQuery("select p from Produto p order by p.id desc", Produto.class)
                    .getResultList();
        }
    }

    /**
     * Consulta o histórico de revisões de auditoria de um produto específico usando a API do Hibernate Envers,
     * retornando número da revisão, data/hora, tipo de operação (Inclusão/Alteração/Exclusão) e snapshot dos dados.
     *
     * @param idProduto identificador do produto cujas revisões devem ser consultadas
     * @return lista de {@link ProdutoRevisao} ordenada da revisão mais recente para a mais antiga
     */
    public List<ProdutoRevisao> listarRevisoesPorProduto(int idProduto) {
        // Abre sessão de leitura e consulta as tabelas de auditoria (revinfo + produto_aud) via AuditReader.
        try (Session session = obterSessionFactory().openSession()) {
            AuditReader auditReader = obterAuditReader(session);
            List<?> resultados = auditReader.createQuery()
                    .forRevisionsOfEntity(Produto.class, false, true)
                    .add(AuditEntity.id().eq(idProduto))
                    .addOrder(AuditEntity.revisionNumber().desc())
                    .getResultList();

            List<ProdutoRevisao> revisoes = new ArrayList<>(resultados.size());
            // Cada entrada retornada por forRevisionsOfEntity(..., false, true) é um Object[3]:
            // [0] entidade Produto naquela revisão, [1] DefaultRevisionEntity (id + timestamp), [2] RevisionType.
            for (Object item : resultados) {
                Object[] tupla = (Object[]) item;
                Produto snapshot = (Produto) tupla[0];
                DefaultRevisionEntity revInfo = (DefaultRevisionEntity) tupla[1];
                RevisionType tipo = (RevisionType) tupla[2];

                LocalDateTime dataHora = ProdutoRevisao.converterTimestamp(revInfo.getTimestamp());
                String operacao = ProdutoRevisao.traduzirTipoRevisao(tipo);

                revisoes.add(new ProdutoRevisao(
                        revInfo.getId(),
                        dataHora,
                        operacao,
                        snapshot.getId(),
                        snapshot.getDescricao(),
                        snapshot.toString()));
            }
            return revisoes;
        }
    }

    /**
     * Obtém a {@link SessionFactory} do fornecedor configurado, usando {@link HibernateUtil} como fallback após desserialização.
     *
     * @return instância ativa de {@link SessionFactory}
     */
    private SessionFactory obterSessionFactory() {
        if (sessionFactorySupplier != null) {
            return sessionFactorySupplier.get();
        }
        return HibernateUtil.getSessionFactory();
    }

    /**
     * Obtém o {@link AuditReader} do fornecedor configurado, usando {@link AuditReaderFactory} como fallback.
     *
     * @param session sessão Hibernate ativa
     * @return leitor de auditoria do Hibernate Envers
     */
    private AuditReader obterAuditReader(Session session) {
        if (auditReaderProvider != null) {
            return auditReaderProvider.apply(session);
        }
        return AuditReaderFactory.get(session);
    }
}
