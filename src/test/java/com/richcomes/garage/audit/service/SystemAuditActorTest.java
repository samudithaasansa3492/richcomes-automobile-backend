package com.richcomes.garage.audit.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SystemAuditActorTest {

    @Test
    void positiveActorIdShouldBeReturned() {

        SystemAuditActor actor =
                new SystemAuditActor(99L);

        assertEquals(99L, actor.getId());
    }

    @Test
    void zeroActorIdShouldBeRejected() {

        SystemAuditActor actor =
                new SystemAuditActor(0L);

        assertThrows(
                IllegalStateException.class,
                actor::getId
        );
    }

    @Test
    void negativeActorIdShouldBeRejected() {

        SystemAuditActor actor =
                new SystemAuditActor(-1L);

        assertThrows(
                IllegalStateException.class,
                actor::getId
        );
    }
}
