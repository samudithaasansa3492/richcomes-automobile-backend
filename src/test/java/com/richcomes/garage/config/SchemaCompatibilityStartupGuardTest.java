package com.richcomes.garage.config;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SchemaCompatibilityStartupGuardTest {
    @Test
    void allowsPortalSchemaWithRequiredCustomerProofAndChallenge() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Integer.class))).thenReturn(5);
        when(jdbc.queryForObject(anyString(), eq(Boolean.class))).thenReturn(true);
        assertDoesNotThrow(() -> new SchemaCompatibilityStartupGuard(jdbc).run(null));
        verify(jdbc).queryForObject(anyString(), eq(Integer.class));
        verify(jdbc, times(4)).queryForObject(anyString(), eq(Boolean.class));
    }

    @Test
    void refusesMissingPortalColumns() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Integer.class))).thenReturn(5);
        when(jdbc.queryForObject(anyString(), eq(Boolean.class))).thenReturn(true,true,true,false);
        assertThrows(IllegalStateException.class, () -> new SchemaCompatibilityStartupGuard(jdbc).run(null));
    }

    @Test
    void refusesOldV14SchemaWithNoCustomerProofColumns() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Integer.class))).thenReturn(0);
        when(jdbc.queryForObject(anyString(), eq(Boolean.class))).thenReturn(false);
        var error = assertThrows(IllegalStateException.class,
                () -> new SchemaCompatibilityStartupGuard(jdbc).run(null));
        assertTrue(error.getMessage().contains("schema is not compatible"));
    }

    @Test
    void refusesPartiallyAppliedOrModifiedV23Schema() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Integer.class))).thenReturn(5);
        when(jdbc.queryForObject(anyString(), eq(Boolean.class))).thenReturn(false);
        assertThrows(IllegalStateException.class,
                () -> new SchemaCompatibilityStartupGuard(jdbc).run(null));
    }

    @Test
    void refusesUnavailableSchemaMetadata() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Integer.class))).thenReturn(null);
        when(jdbc.queryForObject(anyString(), eq(Boolean.class))).thenReturn(null);
        assertThrows(IllegalStateException.class,
                () -> new SchemaCompatibilityStartupGuard(jdbc).run(null));
    }

    @Test
    void rejectsV31SchemaEvenWhenExistingCustomerProofGuardPasses() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Integer.class))).thenReturn(5);
        when(jdbc.queryForObject(anyString(), eq(Boolean.class)))
                .thenReturn(true, false, false);
        var error = assertThrows(IllegalStateException.class,
                () -> new SchemaCompatibilityStartupGuard(jdbc).run(null));
        assertTrue(error.getMessage().contains("V32 notification columns or V33 technician UUID"));
    }

    @Test
    void rejectsV32SchemaWithMissingHistoryUuidRelationship() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Integer.class))).thenReturn(5);
        when(jdbc.queryForObject(anyString(), eq(Boolean.class)))
                .thenReturn(true, true, false);
        assertThrows(IllegalStateException.class,
                () -> new SchemaCompatibilityStartupGuard(jdbc).run(null));
    }

    @Test
    void rejectsMissingNotificationColumnsEvenWithHistoryUuidRelationship() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Integer.class))).thenReturn(5);
        when(jdbc.queryForObject(anyString(), eq(Boolean.class)))
                .thenReturn(true, false, true);
        assertThrows(IllegalStateException.class,
                () -> new SchemaCompatibilityStartupGuard(jdbc).run(null));
    }

    @Test
    void rejectsUnavailableNewSchemaMetadata() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Integer.class))).thenReturn(5);
        when(jdbc.queryForObject(anyString(), eq(Boolean.class)))
                .thenReturn(true, null, null);
        assertThrows(IllegalStateException.class,
                () -> new SchemaCompatibilityStartupGuard(jdbc).run(null));
    }

}
