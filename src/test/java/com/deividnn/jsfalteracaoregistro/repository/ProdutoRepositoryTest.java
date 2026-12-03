package com.deividnn.jsfalteracaoregistro.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.deividnn.jsfalteracaoregistro.model.Produto;
import com.deividnn.jsfalteracaoregistro.model.ProdutoRevisao;
import java.util.List;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;
import org.hibernate.envers.AuditReader;
import org.hibernate.envers.DefaultRevisionEntity;
import org.hibernate.envers.RevisionType;
import org.hibernate.envers.query.AuditQuery;
import org.hibernate.envers.query.AuditQueryCreator;
import org.hibernate.envers.query.criteria.AuditCriterion;
import org.hibernate.envers.query.order.AuditOrder;
import org.hibernate.query.SelectionQuery;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Testes unitários para {@link ProdutoRepository} validando persistência transacional,
 * rollback em caso de falha e consulta de revisões via API do Hibernate Envers.
 */
@ExtendWith(MockitoExtension.class)
class ProdutoRepositoryTest {

    /** Mock da fábrica de sessões do Hibernate. */
    @Mock
    private SessionFactory sessionFactory;

    /** Mock da sessão Hibernate aberta por operação. */
    @Mock
    private Session session;

    /** Mock da transação controlada pelo repositório. */
    @Mock
    private Transaction transaction;

    /** Mock de consulta tipada para entidades {@link Produto}. */
    @Mock
    private SelectionQuery<Produto> produtoQuery;

    /** Mock do leitor de auditoria do Hibernate Envers. */
    @Mock
    private AuditReader auditReader;

    /** Mock do criador de consultas Envers. */
    @Mock
    private AuditQueryCreator auditQueryCreator;

    /** Mock da consulta de revisões Envers. */
    @Mock
    private AuditQuery auditQuery;

    /** Instância do repositório sob teste conectada aos mocks de SessionFactory e AuditReader. */
    private ProdutoRepository repository;

    /**
     * Inicializa o repositório apontando para os mocks de {@link SessionFactory} e {@link AuditReader}.
     */
    @BeforeEach
    void setUp() {
        repository = new ProdutoRepository(() -> sessionFactory, ignoredSession -> auditReader);
    }

    /**
     * Verifica que ao salvar um novo produto (id == 0), o repositório chama {@code persist},
     * realiza {@code flush} e confirma a transação (acionando o Envers automaticamente).
     */
    @Test
    void devePersistirNovoProdutoEConfirmarTransacao() {
        Produto novo = new Produto(0, "Cadeira Ergonômica");
        when(sessionFactory.openSession()).thenReturn(session);
        when(session.beginTransaction()).thenReturn(transaction);
        // Simula atribuição do ID pelo banco ao chamar persist(Produto).
        doAnswer(invocation -> {
            Produto arg = invocation.getArgument(0);
            arg.setId(42);
            return null;
        }).when(session).persist(novo);

        Produto resultado = repository.salvar(novo);

        assertEquals(42, resultado.getId());
        verify(session).persist(novo);
        verify(session).flush();
        verify(transaction).commit();
        verify(session).close();
    }

    /**
     * Verifica que ao salvar um produto já existente (id != 0), o repositório chama {@code merge}
     * e confirma a transação para que o Envers registre a revisão de alteração.
     */
    @Test
    void deveAtualizarProdutoExistenteComMerge() {
        Produto existente = new Produto(15, "Mesa Ajustável");
        when(sessionFactory.openSession()).thenReturn(session);
        when(session.beginTransaction()).thenReturn(transaction);
        when(session.merge(existente)).thenReturn(existente);

        Produto resultado = repository.salvar(existente);

        assertEquals(15, resultado.getId());
        verify(session).merge(existente);
        verify(session).flush();
        verify(transaction).commit();
        verify(session).close();
    }

    /**
     * Verifica que falhas durante o salvamento acionam rollback da transação ativa e propagam a exceção.
     */
    @Test
    void deveExecutarRollbackEPropagarExcecaoQuandoFalharAoSalvar() {
        Produto produto = new Produto(0, "Falha");
        when(sessionFactory.openSession()).thenReturn(session);
        when(session.beginTransaction()).thenReturn(transaction);
        when(transaction.isActive()).thenReturn(true);
        doThrow(new RuntimeException("Erro simulado de banco")).when(session).persist(produto);

        RuntimeException lancada = assertThrows(RuntimeException.class, () -> repository.salvar(produto));

        assertEquals("Erro simulado de banco", lancada.getMessage());
        verify(transaction).rollback();
        verify(session).close();
    }

    /**
     * Verifica a listagem de todos os produtos ordenados por ID decrescente.
     */
    @Test
    void deveListarTodosOsProdutosOrdenadosPorIdDesc() {
        List<Produto> esperados = List.of(new Produto(2, "Item B"), new Produto(1, "Item A"));
        when(sessionFactory.openSession()).thenReturn(session);
        when(session.createSelectionQuery("select p from Produto p order by p.id desc", Produto.class))
                .thenReturn(produtoQuery);
        when(produtoQuery.getResultList()).thenReturn(esperados);

        List<Produto> resultado = repository.listarTodos();

        assertEquals(2, resultado.size());
        verify(session).close();
    }

    /**
     * Verifica a conversão das tuplas retornadas pelo Hibernate Envers em {@link ProdutoRevisao}
     * com número de revisão, data/hora e tipo de operação traduzido.
     */
    @Test
    void deveListarRevisoesEnversComDataHoraETipoOperacao() {
        Produto snapshot = new Produto(9, "Teclado Sem Fio");
        DefaultRevisionEntity revInfo = new DefaultRevisionEntity();
        revInfo.setId(3);
        revInfo.setTimestamp(1796304600000L);

        when(sessionFactory.openSession()).thenReturn(session);
        when(auditReader.createQuery()).thenReturn(auditQueryCreator);
        when(auditQueryCreator.forRevisionsOfEntity(Produto.class, false, true)).thenReturn(auditQuery);
        when(auditQuery.add(any(AuditCriterion.class))).thenReturn(auditQuery);
        when(auditQuery.addOrder(any(AuditOrder.class))).thenReturn(auditQuery);
        when(auditQuery.getResultList()).thenReturn(List.<Object[]>of(new Object[] {snapshot, revInfo, RevisionType.MOD}));

        List<ProdutoRevisao> revisoes = repository.listarRevisoesPorProduto(9);

        assertEquals(1, revisoes.size());
        ProdutoRevisao rev = revisoes.getFirst();
        assertEquals(3, rev.getRevisao());
        assertEquals("Alteração", rev.getTipoOperacao());
        assertEquals(9, rev.getIdProduto());
        assertEquals("Teclado Sem Fio", rev.getDescricao());
        assertNotNull(rev.getDataHora());
        assertTrue(rev.getDataHoraFormatada().matches("\\d{2}/\\d{2}/\\d{4} \\d{2}:\\d{2}:\\d{2}"));
        verify(session).close();
    }
}
