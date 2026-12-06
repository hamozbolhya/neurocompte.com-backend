package com.pacioli.core.repositories;

import com.pacioli.core.models.Ecriture;
import jakarta.persistence.Entity;
import org.hibernate.boot.Metadata;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.model.naming.Identifier;
import org.hibernate.boot.model.relational.internal.SqlStringGenerationContextImpl;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.dialect.PostgreSQLDialect;
import org.hibernate.mapping.Table;
import org.hibernate.tool.schema.extract.spi.ColumnInformation;
import org.hibernate.tool.schema.extract.spi.TableInformation;
import org.hibernate.tool.schema.internal.StandardTableMigrator;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;

import java.sql.Types;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/** Tests PostgreSQL schema-update SQL without connecting to an application database. */
class EcritureSchemaUpdateTest {
    private static StandardServiceRegistry registry;
    private static Metadata metadata;
    private static Table table;

    @BeforeAll
    static void loadRealEntityMappings() throws ClassNotFoundException {
        registry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.dialect", PostgreSQLDialect.class.getName())
                .applySetting("hibernate.boot.allow_jdbc_metadata_access", false)
                .build();
        MetadataSources sources = new MetadataSources(registry);
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Entity.class));
        for (var definition : scanner.findCandidateComponents("com.pacioli.core.models")) {
            sources.addAnnotatedClass(Class.forName(definition.getBeanClassName()));
        }
        metadata = sources.buildMetadata();
        table = metadata.getEntityBinding(Ecriture.class.getName()).getTable();
    }

    @AfterAll
    static void closeRegistry() {
        if (registry != null) StandardServiceRegistryBuilder.destroy(registry);
    }

    @Test
    void existingVarchar20NeedsNoStatusAlterationOnRestart() {
        assertThat(statusUpdates(existingStatus(20))).isEmpty();
    }

    @Test
    void resizingExistingStatusDoesNotAppendDefaultToTypeAlteration() {
        assertThat(statusUpdates(existingStatus(255)))
                .containsExactly("alter table if exists Ecriture alter column status set data type varchar(20)");
    }

    @Test
    void addingStatusStillBackfillsExistingRowsWithUnverifiedDefault() {
        assertThat(statusUpdates(mock(TableInformation.class))).singleElement()
                .asString().contains("add column status varchar(20) default 'UNVERIFIED' not null");
    }

    private TableInformation existingStatus(int length) {
        TableInformation existing = mock(TableInformation.class);
        ColumnInformation status = mock(ColumnInformation.class);
        when(existing.getColumn(Identifier.toIdentifier("status"))).thenReturn(status);
        when(status.getTypeCode()).thenReturn(Types.VARCHAR);
        when(status.getColumnSize()).thenReturn(length);
        return existing;
    }

    private List<String> statusUpdates(TableInformation existing) {
        var context = SqlStringGenerationContextImpl.forTests(metadata.getDatabase().getJdbcEnvironment());
        String[] sql = new StandardTableMigrator(new PostgreSQLDialect())
                .getSqlAlterStrings(table, metadata, existing, context);
        return Arrays.stream(sql).filter(statement -> statement.contains("column status ")).toList();
    }
}
