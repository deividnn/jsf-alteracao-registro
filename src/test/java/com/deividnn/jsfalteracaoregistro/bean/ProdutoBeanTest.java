package com.deividnn.jsfalteracaoregistro.bean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.deividnn.jsfalteracaoregistro.model.Produto;
import com.deividnn.jsfalteracaoregistro.model.ProdutoRevisao;
import com.deividnn.jsfalteracaoregistro.repository.ProdutoRepository;
import jakarta.faces.application.FacesMessage;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Testes unitários para {@link ProdutoBean} utilizando JUnit Jupiter e Mockito.
 * Valida inicialização, cadastro, edição, tratamento de exceções encapsuladas e consulta de revisões Envers.
 */
@ExtendWith(MockitoExtension.class)
class ProdutoBeanTest {

    /** Mock do repositório de persistência e auditoria Envers injetado no bean sob teste. */
    @Mock
    private ProdutoRepository produtoRepository;

    /** Lista em memória que captura todas as mensagens JSF emitidas pelo bean durante cada teste. */
    private List<FacesMessage> mensagensCapturadas;

    /** Contador de vezes que o bean solicitou reset do formulário PrimeFaces. */
    private int quantidadeResets;

    /** Instância do bean sob teste com hooks sobrescritos para isolamento sem FacesContext. */
    private ProdutoBean bean;

    /**
     * Prepara o bean isolado e zera os coletores antes de cada cenário de teste.
     */
    @BeforeEach
    void setUp() {
        mensagensCapturadas = new ArrayList<>();
        quantidadeResets = 0;

        // Subclasse anônima intercepta chamadas de UI (FacesMessage e resetInputs) para verificação determinística.
        bean = new ProdutoBean(produtoRepository) {
            @Override
            protected void resetarFormulario() {
                quantidadeResets++;
            }

            @Override
            protected void adicionarMensagem(FacesMessage.Severity severidade, String resumo, String detalhe) {
                mensagensCapturadas.add(new FacesMessage(severidade, resumo, detalhe));
            }
        };
    }

    /**
     * Verifica que {@link ProdutoBean#init()} inicializa o estado e carrega a lista inicial de produtos.
     */
    @Test
    void deveInicializarCarregandoListaDeProdutos() {
        List<Produto> produtosMock = List.of(new Produto(2, "Mouse"), new Produto(1, "Teclado"));
        when(produtoRepository.listarTodos()).thenReturn(produtosMock);

        bean.init();

        assertEquals(0, bean.getProduto().getId());
        assertEquals(2, bean.getProdutos().size());
        assertTrue(bean.getRevisoes().isEmpty());
        verify(produtoRepository).listarTodos();
    }

    /**
     * Verifica o caminho feliz de inclusão de um novo produto, reset do formulário e mensagem de sucesso.
     */
    @Test
    void deveSalvarNovoProdutoLimparFormularioEExibirMensagemDeSucesso() {
        Produto novoProduto = new Produto(0, "Monitor 27");
        Produto produtoSalvo = new Produto(10, "Monitor 27");
        when(produtoRepository.salvar(novoProduto)).thenReturn(produtoSalvo);
        when(produtoRepository.listarTodos()).thenReturn(List.of(produtoSalvo));

        bean.setProduto(novoProduto);
        bean.salvar();

        verify(produtoRepository).salvar(novoProduto);
        verify(produtoRepository).listarTodos();
        assertEquals(0, bean.getProduto().getId());
        assertEquals("", bean.getProduto().getDescricao());
        assertEquals(1, quantidadeResets);
        assertEquals(1, mensagensCapturadas.size());
        assertEquals(FacesMessage.SEVERITY_INFO, mensagensCapturadas.getFirst().getSeverity());
        assertEquals("Produto cadastrado com sucesso.", mensagensCapturadas.getFirst().getDetail());
    }

    /**
     * Verifica o caminho feliz de atualização de um produto existente.
     */
    @Test
    void deveAtualizarProdutoExistenteEExibirMensagemDeAtualizacao() {
        Produto produtoExistente = new Produto(5, "Webcam HD");
        when(produtoRepository.salvar(produtoExistente)).thenReturn(produtoExistente);
        when(produtoRepository.listarTodos()).thenReturn(List.of(produtoExistente));

        bean.setProduto(produtoExistente);
        bean.salvar();

        verify(produtoRepository).salvar(produtoExistente);
        assertEquals(1, mensagensCapturadas.size());
        assertEquals("Produto atualizado com sucesso.", mensagensCapturadas.getFirst().getDetail());
    }

    /**
     * Verifica que uma {@link ConstraintViolationException} encapsulada em causa raiz gera mensagem específica de duplicidade.
     */
    @Test
    void deveTratarViolacaoDeUnicidadeEncapsulada() {
        ConstraintViolationException violacao = new ConstraintViolationException(
                "duplicate key value violates unique constraint",
                new SQLException("23505"),
                "uk_produto_descricao");
        RuntimeException encapsulada = new RuntimeException("Falha ao persistir", violacao);
        when(produtoRepository.salvar(any(Produto.class))).thenThrow(encapsulada);

        bean.setProduto(new Produto(0, "Duplicado"));
        bean.salvar();

        assertEquals(0, quantidadeResets);
        assertEquals(1, mensagensCapturadas.size());
        assertEquals(FacesMessage.SEVERITY_ERROR, mensagensCapturadas.getFirst().getSeverity());
        assertEquals("Descrição duplicada", mensagensCapturadas.getFirst().getSummary());
    }

    /**
     * Verifica que erros inesperados ao salvar exibem mensagem genérica de erro sem derrubar a visualização.
     */
    @Test
    void deveTratarErroGenericoAoSalvar() {
        when(produtoRepository.salvar(any(Produto.class)))
                .thenThrow(new IllegalStateException("Banco indisponível"));

        bean.setProduto(new Produto(0, "Cabo HDMI"));
        bean.salvar();

        assertEquals(1, mensagensCapturadas.size());
        assertEquals(FacesMessage.SEVERITY_ERROR, mensagensCapturadas.getFirst().getSeverity());
        assertEquals("Erro ao salvar", mensagensCapturadas.getFirst().getSummary());
    }

    /**
     * Verifica a consulta de revisões Envers de um produto válido (incluindo data/hora) e o tratamento de entrada nula.
     */
    @Test
    void deveListarRevisoesDoProdutoETratarEntradaNula() {
        LocalDateTime agora = LocalDateTime.of(2026, 12, 3, 10, 30, 0);
        Produto produto = new Produto(3, "Headset", agora, agora);
        ProdutoRevisao revisaoMock = new ProdutoRevisao(
                1, agora, "Inclusão", 3, "Headset", produto.toString());
        when(produtoRepository.listarRevisoesPorProduto(3)).thenReturn(List.of(revisaoMock));

        bean.listarRevisoes(produto);
        assertEquals(1, bean.getRevisoes().size());
        assertEquals("03/12/2026 10:30:00", bean.getRevisoes().getFirst().getDataHoraFormatada());
        assertEquals("Inclusão", bean.getRevisoes().getFirst().getTipoOperacao());

        // Ao receber nulo, deve limpar a lista sem consultar o banco novamente.
        bean.listarRevisoes(null);
        assertTrue(bean.getRevisoes().isEmpty());
    }

    /**
     * Verifica que {@link ProdutoBean#selecionar(Produto)} cria cópia defensiva preservando datas e {@link ProdutoBean#novo()} limpa o estado.
     */
    @Test
    void deveSelecionarCopiaDoProdutoPreservandoDatasELimparNoNovo() {
        LocalDateTime criacao = LocalDateTime.of(2026, 12, 3, 9, 0, 0);
        LocalDateTime atualizacao = LocalDateTime.of(2026, 12, 3, 9, 15, 0);
        Produto original = new Produto(7, "SSD NVMe", criacao, atualizacao);
        bean.setRevisoes(List.of(new ProdutoRevisao(1, criacao, "Inclusão", 7, "SSD NVMe", original.toString())));

        bean.selecionar(original);

        assertNotSame(original, bean.getProduto());
        assertEquals(7, bean.getProduto().getId());
        assertEquals("SSD NVMe", bean.getProduto().getDescricao());
        assertEquals(criacao, bean.getProduto().getDataCriacao());
        assertEquals(atualizacao, bean.getProduto().getDataAtualizacao());
        assertTrue(bean.getRevisoes().isEmpty());
        assertEquals(1, quantidadeResets);

        bean.novo();
        assertEquals(0, bean.getProduto().getId());
        assertEquals("", bean.getProduto().getDescricao());
        assertEquals(2, quantidadeResets);
        verifyNoInteractions(produtoRepository);
    }
}
