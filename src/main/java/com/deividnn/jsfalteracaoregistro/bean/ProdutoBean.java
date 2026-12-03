package com.deividnn.jsfalteracaoregistro.bean;

import com.deividnn.jsfalteracaoregistro.model.Produto;
import com.deividnn.jsfalteracaoregistro.model.ProdutoRevisao;
import com.deividnn.jsfalteracaoregistro.repository.ProdutoRepository;
import jakarta.annotation.PostConstruct;
import jakarta.faces.application.FacesMessage;
import jakarta.faces.context.FacesContext;
import jakarta.faces.view.ViewScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.hibernate.exception.ConstraintViolationException;
import org.primefaces.PrimeFaces;

/**
 * Managed Bean CDI em escopo de visualização ({@link ViewScoped}) que controla a tela de cadastro
 * de produtos e exibição do histórico de revisões auditadas pelo Hibernate Envers ({@link ProdutoRevisao}).
 */
@Named("produtoBean")
@ViewScoped
public class ProdutoBean implements Serializable {

    /** Versão de serialização exigida por beans em escopo {@link ViewScoped}. */
    @Serial
    private static final long serialVersionUID = 1L;

    /** Logger estruturado para diagnóstico de operações e falhas. */
    private static final Logger LOGGER = Logger.getLogger(ProdutoBean.class.getName());

    /** Identificador do formulário principal na página {@code index.xhtml}. */
    private static final String FORM_ID = "form";

    /** Repositório CDI injetado para persistência de produtos e consulta de revisões Envers. */
    @Inject
    private ProdutoRepository produtoRepository;

    /** Produto atualmente vinculado ao formulário de cadastro/edição. */
    private Produto produto;

    /** Lista de produtos exibida na tabela principal. */
    private List<Produto> produtos;

    /** Lista de revisões Envers (com data/hora e tipo de operação) do produto selecionado. */
    private List<ProdutoRevisao> revisoes;

    /**
     * Construtor padrão utilizado pelo container CDI.
     */
    public ProdutoBean() {
    }

    /**
     * Construtor de conveniência para testes unitários permitindo injeção explícita do repositório.
     *
     * @param produtoRepository repositório de produtos e revisões Envers
     */
    public ProdutoBean(ProdutoRepository produtoRepository) {
        this.produtoRepository = produtoRepository;
    }

    /**
     * Inicializa o estado da visualização logo após a construção do bean CDI,
     * preparando um produto vazio e carregando a listagem inicial.
     */
    @PostConstruct
    public void init() {
        this.produto = new Produto();
        this.produtos = new ArrayList<>();
        this.revisoes = new ArrayList<>();
        listar();
    }

    /**
     * Limpa o formulário e o histórico exibido para iniciar o cadastro de um novo produto.
     */
    public void novo() {
        this.produto = new Produto();
        this.produto.setDescricao("");
        this.revisoes = new ArrayList<>();
        resetarFormulario();
    }

    /**
     * Salva o produto atual (inserção ou edição), delegando ao Hibernate Envers o registro automático
     * da revisão com data/hora, recarrega a listagem e exibe feedback ao usuário.
     */
    public void salvar() {
        try {
            // Identifica se a operação é uma inclusão ou edição para compor a mensagem de sucesso.
            boolean edicao = produto.getId() != 0;
            produtoRepository.salvar(produto);

            // Recarrega a tabela de produtos e limpa a seleção/formulário após o sucesso.
            listar();
            this.revisoes = new ArrayList<>();
            this.produto = new Produto();
            this.produto.setDescricao("");
            resetarFormulario();

            String detalhe = edicao ? "Produto atualizado com sucesso." : "Produto cadastrado com sucesso.";
            adicionarMensagem(FacesMessage.SEVERITY_INFO, "Sucesso", detalhe);
        } catch (Exception ex) {
            // Registra o stacktrace completo no log do servidor e exibe mensagem amigável na tela.
            LOGGER.log(Level.SEVERE, "Erro ao salvar produto.", ex);
            if (isViolacaoUnicidade(ex)) {
                adicionarMensagem(
                        FacesMessage.SEVERITY_ERROR,
                        "Descrição duplicada",
                        "Já existe um produto cadastrado com esta descrição.");
            } else {
                adicionarMensagem(
                        FacesMessage.SEVERITY_ERROR,
                        "Erro ao salvar",
                        "Não foi possível salvar o produto. Tente novamente.");
            }
        }
    }

    /**
     * Carrega todos os produtos cadastrados no banco de dados.
     */
    public void listar() {
        try {
            this.produtos = produtoRepository.listarTodos();
        } catch (Exception ex) {
            LOGGER.log(Level.SEVERE, "Erro ao listar produtos.", ex);
            this.produtos = new ArrayList<>();
            adicionarMensagem(
                    FacesMessage.SEVERITY_ERROR,
                    "Erro ao listar",
                    "Não foi possível carregar a lista de produtos.");
        }
    }

    /**
     * Carrega o histórico de revisões Envers ({@link ProdutoRevisao}) para o produto selecionado na tabela.
     *
     * @param produtoSelecionado produto cujo histórico deve ser consultado
     */
    public void listarRevisoes(Produto produtoSelecionado) {
        // Evita consulta desnecessária se nenhum produto válido foi passado.
        if (produtoSelecionado == null) {
            this.revisoes = new ArrayList<>();
            return;
        }
        try {
            this.revisoes = produtoRepository.listarRevisoesPorProduto(produtoSelecionado.getId());
        } catch (Exception ex) {
            LOGGER.log(Level.SEVERE, "Erro ao consultar histórico de revisões Envers do produto.", ex);
            this.revisoes = new ArrayList<>();
            adicionarMensagem(
                    FacesMessage.SEVERITY_ERROR,
                    "Erro ao carregar histórico",
                    "Não foi possível carregar as revisões de alteração do produto.");
        }
    }

    /**
     * Carrega uma cópia do produto selecionado no formulário para edição (preservando datas),
     * evitando mutar o item da tabela antes da confirmação do salvamento.
     *
     * @param produtoSelecionado produto escolhido para edição
     */
    public void selecionar(Produto produtoSelecionado) {
        if (produtoSelecionado == null) {
            return;
        }
        this.produto = new Produto(
                produtoSelecionado.getId(),
                produtoSelecionado.getDescricao(),
                produtoSelecionado.getDataCriacao(),
                produtoSelecionado.getDataAtualizacao());
        this.revisoes = new ArrayList<>();
        resetarFormulario();
    }

    /**
     * Verifica na cadeia de causas da exceção se ocorreu violação de restrição de unicidade.
     *
     * @param throwable exceção capturada
     * @return {@code true} se houver {@link ConstraintViolationException} na cadeia de causas
     */
    private boolean isViolacaoUnicidade(Throwable throwable) {
        Throwable atual = throwable;
        while (atual != null) {
            if (atual instanceof ConstraintViolationException) {
                return true;
            }
            atual = atual.getCause();
        }
        return false;
    }

    /**
     * Reseta os valores submetidos dos componentes de entrada do formulário PrimeFaces quando há contexto JSF ativo.
     */
    protected void resetarFormulario() {
        if (FacesContext.getCurrentInstance() != null) {
            PrimeFaces.current().resetInputs(FORM_ID);
        }
    }

    /**
     * Publica uma {@link FacesMessage} no contexto JSF ativo, quando disponível.
     *
     * @param severidade severidade da mensagem (INFO, WARN, ERROR)
     * @param resumo     título curto da mensagem
     * @param detalhe    descrição detalhada exibida ao usuário
     */
    protected void adicionarMensagem(FacesMessage.Severity severidade, String resumo, String detalhe) {
        FacesContext context = FacesContext.getCurrentInstance();
        if (context != null) {
            context.addMessage(null, new FacesMessage(severidade, resumo, detalhe));
        }
    }

    /**
     * Retorna o produto vinculado ao formulário.
     *
     * @return produto atual
     */
    public Produto getProduto() {
        return produto;
    }

    /**
     * Define o produto vinculado ao formulário.
     *
     * @param produto produto atual
     */
    public void setProduto(Produto produto) {
        this.produto = produto;
    }

    /**
     * Retorna a lista de produtos exibida na tabela principal.
     *
     * @return lista de produtos
     */
    public List<Produto> getProdutos() {
        return produtos;
    }

    /**
     * Define a lista de produtos exibida na tabela principal.
     *
     * @param produtos lista de produtos
     */
    public void setProdutos(List<Produto> produtos) {
        this.produtos = produtos;
    }

    /**
     * Retorna a lista de revisões Envers do produto selecionado.
     *
     * @return lista de revisões
     */
    public List<ProdutoRevisao> getRevisoes() {
        return revisoes;
    }

    /**
     * Define a lista de revisões Envers do produto selecionado.
     *
     * @param revisoes lista de revisões
     */
    public void setRevisoes(List<ProdutoRevisao> revisoes) {
        this.revisoes = revisoes;
    }
}
