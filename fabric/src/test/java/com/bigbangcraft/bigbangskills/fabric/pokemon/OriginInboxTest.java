package com.bigbangcraft.bigbangskills.fabric.pokemon;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OriginInboxTest {
    @Test void chunkWorkerHandsOffOnlyToTheLoadedInstanceOnce() {
        var inbox = new OriginInbox<>();
        var entity = new Object();
        var id = UUID.randomUUID();
        CompletableFuture.runAsync(() -> inbox.record(entity, id, "snack")).join();
        assertNull(inbox.take(new Object()));
        assertEquals(new OriginInbox.Marker(id, "snack"), inbox.take(entity));
        assertNull(inbox.take(entity));
    }

    @Test void serverShutdownDiscardsLateChunkReads() {
        var inbox = new OriginInbox<>();
        var entity = new Object();
        inbox.record(entity, UUID.randomUUID(), "natural");
        inbox.close();
        assertNull(inbox.take(entity));
        CompletableFuture.runAsync(() -> inbox.record(entity, UUID.randomUUID(), "fishing")).join();
        assertNull(inbox.take(entity));
    }
}
