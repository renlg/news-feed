package com.newsfeed.opinion.model; import jakarta.persistence.*; import java.time.*;
@Entity @Table(name="op_sync_cursor") public class OpSyncCursor { @Id public Long sourceId; @Column(length=128) public String lastExternalId; public LocalDateTime lastFetchedAt; public Long lastSuccessBatchId; @Column(nullable=false) public Integer failCount=0; public LocalDateTime circuitOpenUntil; }
