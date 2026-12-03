# jsf-alteracao-registro

Aplicação web **Jakarta Faces 4.1 + PrimeFaces 16 + Hibernate ORM 7 + Hibernate Envers 7 + PostgreSQL 17** para **cadastro e edição de Produtos com auditoria automática de revisões e registro de data/hora**.

---

## 1. O que o projeto faz

O projeto demonstra o versionamento automático de entidades persistidas em banco relacional utilizando **Hibernate Envers**:

1. Ao acessar a página inicial (`/jsf-alteracao-registro/`), a aplicação lista todos os produtos cadastrados ordenados por ID decrescente em tabela paginada (5 registros por página), exibindo **ID**, **Descrição**, **Criado em** (`dd/MM/yyyy HH:mm:ss`) e **Atualizado em** (`dd/MM/yyyy HH:mm:ss`).
2. O usuário pode **cadastrar um novo produto** informando uma descrição única (até 100 caracteres) ou clicar em **editar** em qualquer linha para carregar o produto no formulário (com o campo `ID` exibido em modo somente leitura).
3. Ao clicar em **Salvar**, dentro da mesma transação Hibernate:
   - O produto é inserido (`persist`, preenchendo `data_criacao` e `data_atualizacao` via `@PrePersist`) ou atualizado (`merge`, renovando `data_atualizacao` via `@PreUpdate`) na tabela `produto`.
   - O **Hibernate Envers** intercepta automaticamente o commit da entidade `@Audited` e grava a revisão correspondente nas tabelas `revinfo` (número da revisão + timestamp) e `produto_aud` (snapshot completo do registro + tipo de operação `ADD`/`MOD`/`DEL`).
4. Ao clicar em **histórico** em qualquer linha da tabela de produtos, a aplicação consulta o `AuditReader` do Envers e exibe a tabela de revisões com **Revisão**, **Data/Hora**, **Operação** (`Inclusão`, `Alteração`, `Exclusão`), **ID Produto**, **Descrição** e **Dados**, ordenada da revisão mais recente para a mais antiga.
5. Caso o usuário tente cadastrar uma descrição já existente, a violação de unicidade é tratada e exibida como mensagem amigável na tela.

---

## 2. Estrutura do projeto

```text
jsf-alteracao-registro/
├── docker/
│   └── postgres/
│       └── init.sql                           # DDL PostgreSQL 17 (produto, revinfo, revinfo_seq e produto_aud)
├── scripts/
│   ├── setup-env.ps1                          # Setup automático e validação no Windows (JDK 25 + Kiri)
│   └── setup-env.sh                           # Setup automático e validação no Linux (JDK 25 + Kiri)
├── src/
│   ├── main/
│   │   ├── java/com/deividnn/jsfalteracaoregistro/
│   │   │   ├── bean/
│   │   │   │   └── ProdutoBean.java           # Managed Bean CDI (@Named, @ViewScoped) da tela
│   │   │   ├── config/
│   │   │   │   └── HibernateUtil.java         # Inicialização da SessionFactory com suporte a env vars / H2
│   │   │   ├── model/
│   │   │   │   ├── Produto.java               # Entidade JPA @Audited com dataCriacao e dataAtualizacao
│   │   │   │   └── ProdutoRevisao.java        # DTO de revisão Envers (revisão, data/hora, operação e snapshot)
│   │   │   └── repository/
│   │   │       └── ProdutoRepository.java     # Persistência Hibernate 7 e consultas de histórico via AuditReader
│   │   ├── resources/
│   │   │   └── hibernate.cfg.xml              # Configuração base do Hibernate ORM 7 / Envers (PostgreSQL)
│   │   └── webapp/
│   │       ├── META-INF/
│   │       │   └── context.xml                # Context path /jsf-alteracao-registro e BeanManager (Weld)
│   │       ├── WEB-INF/
│   │       │   ├── beans.xml                  # Descritor CDI 4.1 (bean-discovery-mode="annotated")
│   │       │   └── web.xml                    # Descritor Servlet 6.1 / Jakarta Faces 4.1
│   │       └── index.xhtml                    # Interface Facelets + PrimeFaces 16
│   └── test/
│       └── java/com/deividnn/jsfalteracaoregistro/
│           ├── bean/
│           │   └── ProdutoBeanTest.java       # Testes unitários do ProdutoBean (JUnit 6 + Mockito)
│           ├── it/
│           │   └── ProdutoFlowIT.java         # Teste integrado E2E (Tomcat 11 embarcado + H2 + Envers + HtmlUnit)
│           └── repository/
│               └── ProdutoRepositoryTest.java # Testes unitários do ProdutoRepository / AuditReader
├── .dockerignore                              # Exclusões do contexto de build da imagem Docker
├── .gitignore                                 # Exclusões Git (Maven, Java, IDEs, SO)
├── compose.yaml                               # Stack Compose para Kiri (PostgreSQL 17 + Tomcat 11 + TZ)
├── Dockerfile                                 # Build multi-stage (Maven 3.9 JDK 25 -> Tomcat 11 JRE 25)
├── pom.xml                                    # Manifesto Maven (groupId com.deividnn, Java 25)
└── README.md                                  # Documentação do projeto
```

---

## 3. Tecnologias e versões

| Componente | Tecnologia / Artefato | Versão |
| :--- | :--- | :--- |
| **Runtime / Compilador** | Eclipse Temurin OpenJDK (LTS) | `25` |
| **Servidor de Aplicação** | Apache Tomcat (`tomcat:11-jre25` / embarcado) | `11.0.29` |
| **API Servlet** | `jakarta.servlet:jakarta.servlet-api` | `6.1.0` |
| **Jakarta Faces (Mojarra)** | `org.glassfish:jakarta.faces` | `4.1.21` |
| **CDI (Weld)** | `org.jboss.weld.servlet:weld-servlet-shaded` | `6.0.4.Final` |
| **UI Components** | `org.primefaces:primefaces` *(nativo Jakarta)* | `16.0.3` |
| **ORM & Auditoria** | `org.hibernate.orm:hibernate-core` + `hibernate-envers` | `7.4.17.Final` |
| **Banco de Dados (Container)** | PostgreSQL (`postgres:17-alpine`) | `17` |
| **Driver JDBC PostgreSQL** | `org.postgresql:postgresql` | `42.7.15` |
| **Banco de Dados (Testes `*IT`)** | H2 Database (`com.h2database:h2`, em memória) | `2.5.252` |
| **Testes Unitários** | JUnit Jupiter BOM / Mockito | `6.1.3` / `5.25.0` |
| **Testes Integrados (E2E)** | Apache Tomcat Embed / HtmlUnit | `11.0.29` / `5.9.0` |
| **Plugins Maven** | `compiler` / `war` / `surefire` / `failsafe` | `3.16.0` / `3.5.1` / `3.6.1` / `3.6.1` |
| **Container Runtime** | Kiri ([runkiri.com](https://runkiri.com/)) | Última estável |

---

## 4. Pré-requisitos e setup automático

Para executar a stack completa via container basta ter o **Kiri** instalado. Para compilar/testar localmente com Maven, é necessário também o **JDK 25**.

### Windows (PowerShell)

```powershell
# Instala JDK 25 (winget) e Kiri (runkiri.com) caso não estejam presentes
powershell -ExecutionPolicy Bypass -File scripts\setup-env.ps1

# Apenas valida o ambiente sem instalar nada
powershell -ExecutionPolicy Bypass -File scripts\setup-env.ps1 -SkipInstall
```

### Linux (Bash)

```bash
# Instala JDK 25 (repositório nativo ou fallback Adoptium Temurin 25) e Kiri (.deb/.rpm)
chmod +x scripts/setup-env.sh
./scripts/setup-env.sh

# Apenas valida o ambiente sem instalar nada
./scripts/setup-env.sh --skip-install
```

---

## 5. Como executar localmente com Kiri

### Subir a aplicação (PostgreSQL 17 + Apache Tomcat 11)

```powershell
# Seleciona o contexto Docker do Kiri
docker context use kiri

# Constrói a imagem e sobe os containers em segundo plano
docker compose up -d --build

# Verifica se ambos os containers estão saudáveis (Up (healthy))
docker compose ps
```

> **Nota no Windows/WSL 2:** caso o build via BuildKit/Bake encontre erro de pipe no Kiri, defina `$env:DOCKER_BUILDKIT = "0"` antes de executar `docker compose up -d --build`.

### URL de acesso

- Aplicação principal: **http://localhost:8080/jsf-alteracao-registro/**

### Acompanhar logs e encerrar

```powershell
# Visualizar logs em tempo real
docker compose logs -f

# Parar e remover os containers (mantendo o volume do banco)
docker compose down

# Parar e remover também o volume de dados do PostgreSQL
docker compose down -v
```

### Passo a passo para testar manualmente

1. Acesse **http://localhost:8080/jsf-alteracao-registro/** no navegador.
2. Digite uma descrição (ex.: `Notebook Pro`) e clique em **Salvar**.
3. Confirme que o produto aparece na tabela com as colunas **Criado em** e **Atualizado em** preenchidas e a mensagem **Produto cadastrado com sucesso.**.
4. Clique em **histórico** na linha do produto e verifique a revisão `Inclusão` com número da revisão e **Data/Hora** gravados pelo Hibernate Envers.
5. Clique em **editar**, observe o campo **ID** em modo somente leitura, altere a descrição (ex.: `Notebook Pro 16"`) e clique em **Salvar**.
6. Clique novamente em **histórico** e confirme que tanto a revisão de `Alteração` quanto a de `Inclusão` constam com suas respectivas datas/horas e snapshots.
7. Clique em **Novo** para limpar o formulário.

---

## 6. Como executar os testes

### Somente testes unitários (`*Test`)

Com Maven local:
```powershell
mvn test
```

Ou via container Maven (sem precisar instalar Maven localmente):
```powershell
docker run --rm -v "${PWD}:/workspace" -w /workspace maven:3.9-eclipse-temurin-25 mvn test -B
```

### Testes completos — unitários (`*Test`) + integrados E2E (`*IT` com Tomcat 11 embarcado + H2 + Envers)

Com Maven local:
```powershell
mvn clean verify
```

Ou via container Maven:
```powershell
docker run --rm -v "${PWD}:/workspace" -w /workspace maven:3.9-eclipse-temurin-25 mvn clean verify -B
```
