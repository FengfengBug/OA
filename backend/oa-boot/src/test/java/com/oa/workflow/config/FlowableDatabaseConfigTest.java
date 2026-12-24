package com.oa.workflow.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.SQLException;

import javax.sql.DataSource;

import org.flowable.spring.SpringProcessEngineConfiguration;
import org.junit.jupiter.api.Test;

class FlowableDatabaseConfigTest {

    @Test
    void fillsCatalogFromCurrentConnectionWhenNotExplicitlyConfigured() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getCatalog()).thenReturn("oa");

        SpringProcessEngineConfiguration configuration = new SpringProcessEngineConfiguration();
        FlowableDatabaseConfig.applyCurrentCatalog(dataSource, configuration);

        assertThat(configuration.getDatabaseCatalog()).isEqualTo("oa");
        verify(connection).close();
    }

    @Test
    void keepsExplicitlyConfiguredCatalog() {
        DataSource dataSource = mock(DataSource.class);
        SpringProcessEngineConfiguration configuration = new SpringProcessEngineConfiguration();
        configuration.setDatabaseCatalog("explicit_db");

        FlowableDatabaseConfig.applyCurrentCatalog(dataSource, configuration);

        assertThat(configuration.getDatabaseCatalog()).isEqualTo("explicit_db");
        verifyNoInteractions(dataSource);
    }

    @Test
    void failsFastWhenCatalogCannotBeResolved() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenThrow(new SQLException("connection unavailable"));

        SpringProcessEngineConfiguration configuration = new SpringProcessEngineConfiguration();

        assertThatThrownBy(() -> FlowableDatabaseConfig.applyCurrentCatalog(dataSource, configuration))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("catalog");
    }
}