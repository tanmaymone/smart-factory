package com.factory.central.registry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.factory.central.access.ActorContext;
import com.factory.central.access.EdgeSiteCredentialRepository;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.cache.EdgeHealthState;
import com.factory.central.cache.StalenessProperties;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionTemplate;

@Tag("SF-REG-DELETE")
@ExtendWith(MockitoExtension.class)
class RegistryScopeDeleteServiceTest {

    @Mock
    private SiteRepository siteRepository;

    @Mock
    private LineRepository lineRepository;

    @Mock
    private TagMappingRepository tagMappingRepository;

    @Mock
    private EdgeSiteCredentialRepository credentialRepository;

    @Mock
    private RegistryLivenessService livenessService;

    @Mock
    private SiteConfigRevisionService revisionService;

    @Mock
    private EdgeHealthCache edgeHealthCache;

    @Mock
    private LogbookRetentionGuard logbookRetentionGuard;

    private RegistryScopeDeleteService service;

    private static TransactionTemplate passthroughTemplate() {
        TransactionTemplate template = org.mockito.Mockito.mock(TransactionTemplate.class);
        lenient()
                .when(template.execute(org.mockito.Mockito.any()))
                .thenAnswer(inv -> {
                    org.springframework.transaction.support.TransactionCallback<?> cb = inv.getArgument(0);
                    return cb.doInTransaction(null);
                });
        return template;
    }

    @BeforeEach
    void setUp() {
        service = new RegistryScopeDeleteService(
                siteRepository,
                lineRepository,
                tagMappingRepository,
                credentialRepository,
                livenessService,
                revisionService,
                edgeHealthCache,
                new StalenessProperties(),
                logbookRetentionGuard,
                passthroughTemplate(),
                java.time.Clock.systemUTC());
    }

    @Test
    void previewSiteFlagsActiveLifecycle() {
        Site site = new Site("TEST", "Test", "UTC", SiteStatus.ONLINE, RegistryLifecycle.ACTIVE, null, null);
        when(siteRepository.findById("TEST")).thenReturn(Optional.of(site));
        when(lineRepository.countBySiteId("TEST")).thenReturn(1L);
        when(tagMappingRepository.countBySiteId("TEST")).thenReturn(2L);
        when(credentialRepository.countActiveBySiteId("TEST")).thenReturn(0L);
        when(edgeHealthCache.get("TEST")).thenReturn(Optional.empty());
        when(logbookRetentionGuard.readingCount(eq("TEST"), isNull())).thenReturn(0L);

        RegistryDeletePreviewResponse preview = service.previewSite("TEST", false);
        assertThat(preview.blockers()).contains(RegistryErrorCode.REGISTRY_NOT_DRAFT);
    }

    @Test
    void deleteLineRejectsActive() {
        Line line = new Line("TEST", "LINE-A", "Line A", RegistryLifecycle.ACTIVE);
        when(lineRepository.findById(new LineId("TEST", "LINE-A"))).thenReturn(Optional.of(line));
        when(tagMappingRepository.countBySiteIdAndLineId("TEST", "LINE-A")).thenReturn(0L);
        when(credentialRepository.countActiveBySiteId("TEST")).thenReturn(0L);
        when(edgeHealthCache.get("TEST")).thenReturn(Optional.empty());
        when(logbookRetentionGuard.readingCount("TEST", "LINE-A")).thenReturn(0L);

        assertThatThrownBy(() -> service.deleteLine(ActorContext.anonymous(), "TEST", "LINE-A"))
                .isInstanceOf(RegistryException.class)
                .extracting(ex -> ((RegistryException) ex).getCode())
                .isEqualTo(RegistryErrorCode.REGISTRY_NOT_DRAFT);

        verify(lineRepository, never()).delete(any());
    }

    @Test
    void clearDemoDataRemovesActiveSeedSites() {
        Site indore = new Site("INDORE", "Indore", "UTC", SiteStatus.ONLINE, RegistryLifecycle.ACTIVE, null, null);
        when(siteRepository.findById("INDORE")).thenReturn(Optional.of(indore));
        when(siteRepository.findById("PUNE")).thenReturn(Optional.empty());
        when(lineRepository.countBySiteId("INDORE")).thenReturn(1L);
        when(tagMappingRepository.countBySiteId("INDORE")).thenReturn(1L);
        when(credentialRepository.countActiveBySiteId("INDORE")).thenReturn(0L);
        when(edgeHealthCache.get("INDORE")).thenReturn(Optional.empty());
        when(logbookRetentionGuard.readingCount(eq("INDORE"), isNull())).thenReturn(0L);
        when(lineRepository.findBySiteId("INDORE")).thenReturn(List.of());
        when(credentialRepository.findBySiteIdOrderByCreatedAtDesc("INDORE")).thenReturn(List.of());

        service.clearDemoData(ActorContext.anonymous());

        verify(siteRepository).delete(indore);
    }

    @Test
    void clearDemoDataBlocksWhenEdgeOnlineWithoutDeletingOtherDemoSites() {
        Instant now = Instant.parse("2026-06-01T12:00:00Z");
        service = new RegistryScopeDeleteService(
                siteRepository,
                lineRepository,
                tagMappingRepository,
                credentialRepository,
                livenessService,
                revisionService,
                edgeHealthCache,
                new StalenessProperties(),
                logbookRetentionGuard,
                passthroughTemplate(),
                Clock.fixed(now, ZoneOffset.UTC));

        Site indore = new Site("INDORE", "Indore", "UTC", SiteStatus.ONLINE, RegistryLifecycle.ACTIVE, null, null);
        Site pune = new Site("PUNE", "Pune", "UTC", SiteStatus.ONLINE, RegistryLifecycle.ACTIVE, null, null);
        when(siteRepository.findById("INDORE")).thenReturn(Optional.of(indore));
        when(siteRepository.findById("PUNE")).thenReturn(Optional.of(pune));
        when(lineRepository.countBySiteId("INDORE")).thenReturn(0L);
        when(tagMappingRepository.countBySiteId("INDORE")).thenReturn(0L);
        when(credentialRepository.countActiveBySiteId("INDORE")).thenReturn(0L);
        when(edgeHealthCache.get("INDORE"))
                .thenReturn(Optional.of(new EdgeHealthState(
                        "INDORE", now, now, true, "UP", 1L, "OPC_UA", "opc.tcp://localhost", 0)));
        when(logbookRetentionGuard.readingCount(eq("INDORE"), isNull())).thenReturn(0L);

        assertThatThrownBy(() -> service.clearDemoData(ActorContext.anonymous()))
                .isInstanceOf(RegistryException.class)
                .extracting(ex -> ((RegistryException) ex).getCode())
                .isEqualTo(RegistryErrorCode.EDGE_ONLINE);

        verify(siteRepository, never()).delete(any());
    }

    @Test
    void clearDemoDataBlocksWhenEdgeOnline() {
        Instant now = Instant.parse("2026-06-01T12:00:00Z");
        service = new RegistryScopeDeleteService(
                siteRepository,
                lineRepository,
                tagMappingRepository,
                credentialRepository,
                livenessService,
                revisionService,
                edgeHealthCache,
                new StalenessProperties(),
                logbookRetentionGuard,
                passthroughTemplate(),
                Clock.fixed(now, ZoneOffset.UTC));

        Site indore = new Site("INDORE", "Indore", "UTC", SiteStatus.ONLINE, RegistryLifecycle.ACTIVE, null, null);
        when(siteRepository.findById("INDORE")).thenReturn(Optional.of(indore));
        lenient().when(siteRepository.findById("PUNE")).thenReturn(Optional.empty());
        when(lineRepository.countBySiteId("INDORE")).thenReturn(0L);
        when(tagMappingRepository.countBySiteId("INDORE")).thenReturn(0L);
        when(credentialRepository.countActiveBySiteId("INDORE")).thenReturn(0L);
        when(edgeHealthCache.get("INDORE"))
                .thenReturn(Optional.of(new EdgeHealthState(
                        "INDORE", now, now, true, "UP", 1L, "OPC_UA", "opc.tcp://localhost", 0)));
        when(logbookRetentionGuard.readingCount(eq("INDORE"), isNull())).thenReturn(0L);

        assertThatThrownBy(() -> service.clearDemoData(ActorContext.anonymous()))
                .isInstanceOf(RegistryException.class)
                .extracting(ex -> ((RegistryException) ex).getCode())
                .isEqualTo(RegistryErrorCode.EDGE_ONLINE);

        verify(siteRepository, never()).delete(any());
    }

    @Test
    void clearDemoDataNoOpWhenSeedSitesAbsent() {
        when(siteRepository.findById("INDORE")).thenReturn(Optional.empty());
        when(siteRepository.findById("PUNE")).thenReturn(Optional.empty());

        service.clearDemoData(ActorContext.anonymous());

        verify(siteRepository, never()).delete(any());
    }
}