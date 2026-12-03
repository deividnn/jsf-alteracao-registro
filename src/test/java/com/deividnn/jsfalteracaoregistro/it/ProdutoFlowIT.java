package com.deividnn.jsfalteracaoregistro.it;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.deividnn.jsfalteracaoregistro.config.HibernateUtil;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.catalina.Context;
import org.apache.catalina.startup.Tomcat;
import org.htmlunit.BrowserVersion;
import org.htmlunit.HttpMethod;
import org.htmlunit.Page;
import org.htmlunit.WebClient;
import org.htmlunit.WebRequest;
import org.htmlunit.html.HtmlInput;
import org.htmlunit.html.HtmlPage;
import org.htmlunit.util.NameValuePair;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Teste integrado ponta a ponta ({@code *IT}) que sobe o WAR real empacotado em um
 * Apache Tomcat 11 embarcado (porta aleatória) conectado a um banco H2 em memória,
 * validando via HtmlUnit todo o fluxo HTTP/AJAX de cadastro, edição, timestamps e revisões Hibernate Envers.
 */
class ProdutoFlowIT {

    /** Context path original preservado pela aplicação. */
    private static final String CONTEXT_PATH = "/jsf-alteracao-registro";

    /** Expressão regular para extrair o token ViewState atualizado de respostas parciais JSF/PrimeFaces. */
    private static final Pattern VIEW_STATE_PATTERN = Pattern.compile(
            "<update id=\"[^\"]*jakarta\\.faces\\.ViewState[^\"]*\"><!\\[CDATA\\[([^\\]]+)]]></update>");

    /** Padrão brasileiro de data e hora (dd/MM/yyyy HH:mm:ss) esperado na tabela de produtos e revisões Envers. */
    private static final Pattern DATA_HORA_PATTERN = Pattern.compile("\\d{2}/\\d{2}/\\d{4} \\d{2}:\\d{2}:\\d{2}");

    /** Instância do servidor Apache Tomcat 11 embarcado. */
    private static Tomcat tomcat;

    /** Diretório temporário de trabalho do Tomcat embarcado. */
    private static Path tomcatBaseDir;

    /** URL base da aplicação publicada na porta aleatória escolhida pelo Tomcat. */
    private static String baseUrl;

    /**
     * Configura o banco H2 em memória via system properties e inicia o Tomcat 11 embarcado
     * com o WAR real da aplicação antes da execução dos testes integrados.
     *
     * @throws Exception em caso de erro ao iniciar o servidor embarcado
     */
    @BeforeAll
    static void iniciarServidor() throws Exception {
        // Sobrescreve configurações do HibernateUtil para usar banco H2 em memória (modo nativo compatível com H2Dialect + Envers).
        System.setProperty("db.driver", "org.h2.Driver");
        System.setProperty("db.url", "jdbc:h2:mem:jsf_alteracao_registro_it;DB_CLOSE_DELAY=-1");
        System.setProperty("db.user", "sa");
        System.setProperty("db.password", "");
        System.setProperty("hibernate.hbm2ddl.auto", "create-drop");

        // Garante que nenhuma SessionFactory anterior permaneça aberta.
        HibernateUtil.shutdown();

        // Localiza o diretório expandido do WAR gerado pelo maven-war-plugin.
        String warDirPath = System.getProperty("war.dir", "target/jsf-alteracao-registro");
        File warDir = new File(warDirPath).getAbsoluteFile();
        assertTrue(warDir.exists() && warDir.isDirectory(),
                "Diretório do WAR empacotado não encontrado em: " + warDir.getAbsolutePath());

        // Cria diretório base temporário para o Tomcat embarcado e habilita JNDI (necessário para Weld BeanManager).
        tomcatBaseDir = Files.createTempDirectory("tomcat-jsf-alteracao-registro-it");
        tomcat = new Tomcat();
        tomcat.setBaseDir(tomcatBaseDir.toAbsolutePath().toString());
        tomcat.setPort(0);
        tomcat.enableNaming();
        // Inicializa o conector HTTP padrão na porta aleatória.
        tomcat.getConnector();

        // Registra a aplicação web real no context path original.
        Context context = tomcat.addWebapp(CONTEXT_PATH, warDir.getAbsolutePath());
        context.setConfigFile(new File(warDir, "META-INF/context.xml").toURI().toURL());

        // Sobe o servidor embarcado e monta a URL local.
        tomcat.start();
        int porta = tomcat.getConnector().getLocalPort();
        baseUrl = "http://localhost:" + porta + CONTEXT_PATH + "/";
    }

    /**
     * Fecha a SessionFactory do Hibernate, encerra o Tomcat embarcado e limpa propriedades de teste.
     *
     * @throws Exception em caso de falha no encerramento do servidor
     */
    @AfterAll
    static void encerrarServidor() throws Exception {
        HibernateUtil.shutdown();
        if (tomcat != null) {
            tomcat.stop();
            tomcat.destroy();
        }
        System.clearProperty("db.driver");
        System.clearProperty("db.url");
        System.clearProperty("db.user");
        System.clearProperty("db.password");
        System.clearProperty("hibernate.hbm2ddl.auto");
    }

    /**
     * Valida o fluxo completo ponta a ponta mantendo a mesma sessão HTTP (JSESSIONID) e ViewState:
     * 1) Carregamento inicial HTTP 200;
     * 2) Cadastro de produto via AJAX (com datas/horas preenchidas automaticamente);
     * 3) Consulta do histórico Envers exibindo revisão de "Inclusão" com data/hora;
     * 4) Seleção para edição com campo ID somente leitura e salvamento da alteração;
     * 5) Consulta do histórico Envers exibindo "Alteração" e "Inclusão" com data/hora;
     * 6) Limpeza do formulário pelo botão "Novo".
     *
     * @throws Exception em caso de erro de comunicação HTTP no HtmlUnit
     */
    @Test
    void deveExecutarFluxoCompletoDeCadastroEdicaoEAuditoriaEnversComDatasHoras() throws Exception {
        try (WebClient webClient = new WebClient(BrowserVersion.CHROME)) {
            // Mantém cookies/sessão ativos; desabilita parser JS Rhino do HtmlUnit incompatível com sintaxe ES6 do PrimeFaces 16.
            webClient.getOptions().setJavaScriptEnabled(false);
            webClient.getOptions().setCssEnabled(false);
            webClient.getOptions().setThrowExceptionOnFailingStatusCode(false);

            // 1. Carregamento inicial da página principal e captura do ViewState da sessão.
            HtmlPage paginaInicial = webClient.getPage(baseUrl);
            assertEquals(200, paginaInicial.getWebResponse().getStatusCode());
            assertTrue(paginaInicial.asNormalizedText().contains("Cadastro de Produto"));
            assertTrue(paginaInicial.asNormalizedText().contains("Nenhum produto cadastrado."));

            HtmlInput viewStateInput = paginaInicial.getElementByName("jakarta.faces.ViewState");
            assertNotNull(viewStateInput, "Campo oculto jakarta.faces.ViewState deve estar presente no formulário.");
            String viewState = viewStateInput.getValue();
            String formActionUrl = baseUrl + "index.jsf";

            // 2. Cadastro de um novo produto via requisição parcial AJAX.
            String respostaCadastro = enviarAjaxFaces(
                    webClient,
                    formActionUrl,
                    viewState,
                    "form:btnSalvar",
                    "@all",
                    Map.of("form:descricao", "Teclado Mecânico"));
            assertTrue(respostaCadastro.contains("Teclado Mecânico"));
            assertTrue(respostaCadastro.contains("Produto cadastrado com sucesso."));
            assertTrue(DATA_HORA_PATTERN.matcher(respostaCadastro).find(),
                    "A tabela de produtos deve exibir data e hora de criação/atualização.");
            viewState = atualizarViewState(respostaCadastro, viewState);

            // 3. Consulta do histórico Envers após a inclusão.
            String respostaPrimeiraRevisao = enviarAjaxFaces(
                    webClient,
                    formActionUrl,
                    viewState,
                    "form:tabelaProdutos:0:linkHistorico",
                    "form:tabelaProdutos:0:linkHistorico",
                    Map.of());
            assertTrue(respostaPrimeiraRevisao.contains("Inclusão"));
            assertTrue(respostaPrimeiraRevisao.contains("Produto{id=1, descricao=Teclado Mecânico}"));
            assertTrue(DATA_HORA_PATTERN.matcher(respostaPrimeiraRevisao).find(),
                    "A revisão Envers deve exibir data e hora formatada.");
            viewState = atualizarViewState(respostaPrimeiraRevisao, viewState);

            // 4. Seleciona o produto para edição e valida que o campo ID é renderizado como somente leitura.
            String respostaSelecao = enviarAjaxFaces(
                    webClient,
                    formActionUrl,
                    viewState,
                    "form:tabelaProdutos:0:linkEditar",
                    "form:tabelaProdutos:0:linkEditar",
                    Map.of());
            assertTrue(respostaSelecao.contains("id=\"form:idProduto\""));
            assertTrue(respostaSelecao.contains("readonly=\"readonly\""));
            assertTrue(respostaSelecao.contains("value=\"1\""));
            assertTrue(respostaSelecao.contains("Teclado Mecânico"));
            viewState = atualizarViewState(respostaSelecao, viewState);

            // 5. Altera a descrição e salva a edição via AJAX.
            String respostaEdicao = enviarAjaxFaces(
                    webClient,
                    formActionUrl,
                    viewState,
                    "form:btnSalvar",
                    "@all",
                    Map.of("form:idProduto", "1", "form:descricao", "Teclado Mecânico RGB"));
            assertTrue(respostaEdicao.contains("Teclado Mecânico RGB"));
            assertTrue(respostaEdicao.contains("Produto atualizado com sucesso."));
            viewState = atualizarViewState(respostaEdicao, viewState);

            // 6. Consulta novamente o histórico Envers e valida inclusão e alteração registradas com timestamps.
            String respostaHistoricoCompleto = enviarAjaxFaces(
                    webClient,
                    formActionUrl,
                    viewState,
                    "form:tabelaProdutos:0:linkHistorico",
                    "form:tabelaProdutos:0:linkHistorico",
                    Map.of());
            assertTrue(respostaHistoricoCompleto.contains("Alteração"));
            assertTrue(respostaHistoricoCompleto.contains("Inclusão"));
            assertTrue(respostaHistoricoCompleto.contains("Produto{id=1, descricao=Teclado Mecânico RGB}"));
            assertTrue(respostaHistoricoCompleto.contains("Produto{id=1, descricao=Teclado Mecânico}"));
            viewState = atualizarViewState(respostaHistoricoCompleto, viewState);

            // 7. Seleciona para edição e aciona "Novo" para confirmar limpeza completa do formulário.
            String respostaReabrirEdicao = enviarAjaxFaces(
                    webClient,
                    formActionUrl,
                    viewState,
                    "form:tabelaProdutos:0:linkEditar",
                    "form:tabelaProdutos:0:linkEditar",
                    Map.of());
            assertTrue(respostaReabrirEdicao.contains("id=\"form:idProduto\""));
            viewState = atualizarViewState(respostaReabrirEdicao, viewState);

            String respostaNovo = enviarAjaxFaces(
                    webClient,
                    formActionUrl,
                    viewState,
                    "form:btnNovo",
                    "form:btnNovo",
                    Map.of());
            assertFalse(respostaNovo.contains("id=\"form:idProduto\""));
        }
    }

    /**
     * Envia uma requisição POST AJAX no protocolo padrão do Jakarta Faces / PrimeFaces preservando cookies da sessão.
     *
     * @param webClient   cliente HtmlUnit com sessão ativa
     * @param url         URL de destino ({@code index.jsf})
     * @param viewState   token {@code jakarta.faces.ViewState} atual da visão
     * @param source      clientId do componente acionador
     * @param execute     alvo de execução parcial ({@code @all} ou clientId)
     * @param camposExtra campos adicionais do formulário submetidos na requisição
     * @return corpo XML da resposta parcial ({@code <partial-response>})
     * @throws Exception em caso de erro de rede ou HTTP
     */
    private String enviarAjaxFaces(
            WebClient webClient,
            String url,
            String viewState,
            String source,
            String execute,
            Map<String, String> camposExtra) throws Exception {
        WebRequest request = new WebRequest(URI.create(url).toURL(), HttpMethod.POST);
        request.setCharset(StandardCharsets.UTF_8);
        request.setAdditionalHeader("Faces-Request", "partial/ajax");
        request.setAdditionalHeader("X-Requested-With", "XMLHttpRequest");

        List<NameValuePair> params = new ArrayList<>();
        params.add(new NameValuePair("jakarta.faces.partial.ajax", "true"));
        params.add(new NameValuePair("jakarta.faces.source", source));
        params.add(new NameValuePair("jakarta.faces.partial.execute", execute));
        params.add(new NameValuePair("jakarta.faces.partial.render", "form"));
        params.add(new NameValuePair(source, source));
        params.add(new NameValuePair("form", "form"));
        params.add(new NameValuePair("jakarta.faces.ViewState", viewState));

        for (Map.Entry<String, String> entry : camposExtra.entrySet()) {
            params.add(new NameValuePair(entry.getKey(), entry.getValue()));
        }
        request.setRequestParameters(params);

        Page responsePage = webClient.getPage(request);
        assertEquals(200, responsePage.getWebResponse().getStatusCode());
        return responsePage.getWebResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    /**
     * Extrai o novo {@code ViewState} da resposta parcial quando retornado pelo servidor, mantendo o atual caso contrário.
     *
     * @param respostaXml    conteúdo XML da resposta parcial
     * @param viewStateAtual valor anterior do ViewState
     * @return ViewState atualizado para a próxima requisição
     */
    private String atualizarViewState(String respostaXml, String viewStateAtual) {
        Matcher matcher = VIEW_STATE_PATTERN.matcher(respostaXml);
        return matcher.find() ? matcher.group(1) : viewStateAtual;
    }
}
