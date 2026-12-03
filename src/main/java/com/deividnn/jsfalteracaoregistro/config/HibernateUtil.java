package com.deividnn.jsfalteracaoregistro.config;

import java.util.logging.Level;
import java.util.logging.Logger;
import org.hibernate.SessionFactory;
import org.hibernate.boot.Metadata;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.model.naming.ImplicitNamingStrategyJpaCompliantImpl;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.service.ServiceRegistry;

/**
 * Classe utilitária responsável por construir e fornecer a {@link SessionFactory} do Hibernate ORM 7.
 * Permite sobrescrever configurações de banco de dados via propriedades de sistema ou variáveis de ambiente,
 * possibilitando executar com PostgreSQL em container e H2 em memória nos testes integrados.
 */
public final class HibernateUtil {

    /** Logger estruturado para eventos de inicialização e encerramento do Hibernate. */
    private static final Logger LOGGER = Logger.getLogger(HibernateUtil.class.getName());

    /** Instância singleton volátil da fábrica de sessões Hibernate. */
    private static volatile SessionFactory sessionFactory;

    /**
     * Construtor privado para impedir instanciação desta classe utilitária.
     */
    private HibernateUtil() {
    }

    /**
     * Retorna a instância ativa de {@link SessionFactory}, inicializando-a sob demanda de forma thread-safe.
     *
     * @return fábrica de sessões Hibernate pronta para uso
     */
    public static SessionFactory getSessionFactory() {
        // Double-checked locking para evitar sincronização desnecessária após a inicialização.
        if (sessionFactory == null || sessionFactory.isClosed()) {
            synchronized (HibernateUtil.class) {
                if (sessionFactory == null || sessionFactory.isClosed()) {
                    sessionFactory = buildSessionFactory();
                }
            }
        }
        return sessionFactory;
    }

    /**
     * Constrói a {@link SessionFactory} carregando {@code hibernate.cfg.xml} e aplicando eventuais
     * sobrescritas de variáveis de ambiente ou system properties.
     *
     * @return nova instância de {@link SessionFactory}
     */
    private static SessionFactory buildSessionFactory() {
        try {
            // Inicia o builder carregando o descritor base hibernate.cfg.xml do classpath.
            StandardServiceRegistryBuilder registryBuilder = new StandardServiceRegistryBuilder()
                    .configure("hibernate.cfg.xml");

            // Aplica sobrescritas opcionais (prioridade: System Property -> Variável de Ambiente).
            aplicarConfiguracaoOpcional(registryBuilder, "hibernate.connection.driver_class", "db.driver", "DB_DRIVER");
            aplicarConfiguracaoOpcional(registryBuilder, "hibernate.connection.url", "db.url", "DB_URL");
            aplicarConfiguracaoOpcional(registryBuilder, "hibernate.connection.username", "db.user", "DB_USER");
            aplicarConfiguracaoOpcional(registryBuilder, "hibernate.connection.password", "db.password", "DB_PASSWORD");
            aplicarConfiguracaoOpcional(registryBuilder, "hibernate.hbm2ddl.auto", "hibernate.hbm2ddl.auto", "HIBERNATE_HBM2DDL_AUTO");
            aplicarConfiguracaoOpcional(registryBuilder, "hibernate.show_sql", "hibernate.show_sql", "HIBERNATE_SHOW_SQL");

            // Constrói o registro de serviços e os metadados das entidades mapeadas.
            ServiceRegistry standardRegistry = registryBuilder.build();
            Metadata metadata = new MetadataSources(standardRegistry)
                    .getMetadataBuilder()
                    .applyImplicitNamingStrategy(ImplicitNamingStrategyJpaCompliantImpl.INSTANCE)
                    .build();

            LOGGER.info("SessionFactory do Hibernate inicializada com sucesso.");
            return metadata.getSessionFactoryBuilder().build();
        } catch (Throwable ex) {
            // Registra o erro detalhado antes de propagar falha crítica de inicialização.
            LOGGER.log(Level.SEVERE, "Falha ao inicializar a SessionFactory do Hibernate.", ex);
            throw new ExceptionInInitializerError(ex);
        }
    }

    /**
     * Sobrescreve uma propriedade do Hibernate caso exista valor definido em system property ou variável de ambiente.
     *
     * @param builder          builder do registro de serviços do Hibernate
     * @param hibernatePropKey chave oficial da propriedade do Hibernate
     * @param sysPropKey       chave da propriedade JVM (-D...)
     * @param envVarKey        nome da variável de ambiente do sistema operacional
     */
    private static void aplicarConfiguracaoOpcional(
            StandardServiceRegistryBuilder builder,
            String hibernatePropKey,
            String sysPropKey,
            String envVarKey) {
        // Verifica primeiro a propriedade JVM (usada em testes integrados com H2).
        String valor = System.getProperty(sysPropKey);
        // Caso não definida na JVM, tenta ler a variável de ambiente (usada no Docker/Kiri).
        if (valor == null || valor.isBlank()) {
            valor = System.getenv(envVarKey);
        }
        // Aplica a sobrescrita somente se houver um valor não vazio.
        if (valor != null && !valor.isBlank()) {
            builder.applySetting(hibernatePropKey, valor);
        }
    }

    /**
     * Fecha a {@link SessionFactory} ativa de forma segura, liberando conexões do pool.
     */
    public static synchronized void shutdown() {
        // Fecha apenas se a fábrica já foi instanciada e ainda estiver aberta.
        if (sessionFactory != null && !sessionFactory.isClosed()) {
            sessionFactory.close();
            LOGGER.info("SessionFactory do Hibernate encerrada com sucesso.");
        }
        sessionFactory = null;
    }
}
