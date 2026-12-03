# ==============================================================================
# Stage 1 (builder): Compila e empacota o WAR com Maven 3.9 e Eclipse Temurin 25
# ==============================================================================
FROM maven:3.9-eclipse-temurin-25 AS builder

# Define o diretório de trabalho dentro da imagem de build.
WORKDIR /build

# Copia somente o pom.xml primeiro para aproveitar o cache de dependências do Docker/Kiri.
COPY pom.xml .

# Baixa previamente todas as dependências e plugins em modo batch.
RUN mvn dependency:go-offline -B

# Copia o código-fonte e recursos da aplicação.
COPY src ./src

# Gera o artefato WAR (testes unitários/integrados são executados separadamente via mvn clean verify).
RUN mvn package -DskipTests -B

# ==============================================================================
# Stage 2 (runtime): Imagem enxuta Apache Tomcat 11 com JRE 25
# ==============================================================================
FROM tomcat:11-jre25

# Remove as aplicações padrão do Tomcat para reduzir superfície de ataque e consumo de memória.
RUN rm -rf /usr/local/tomcat/webapps/*

# Copia o WAR empacotado mantendo o context path original /jsf-alteracao-registro/.
COPY --from=builder /build/target/jsf-alteracao-registro.war /usr/local/tomcat/webapps/jsf-alteracao-registro.war

# Expõe a porta HTTP padrão do Apache Tomcat 11.
EXPOSE 8080

# Inicia o servidor Apache Tomcat em primeiro plano.
CMD ["catalina.sh", "run"]
