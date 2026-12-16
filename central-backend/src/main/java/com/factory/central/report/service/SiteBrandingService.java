package com.factory.central.report.service;

import com.factory.central.registry.RegistryScopeLookup;
import com.factory.central.registry.RegistryScopeLookup.SiteScopeInfo;
import com.factory.central.report.ReportIdGenerator;
import com.factory.central.report.ReportProperties;
import com.factory.central.report.domain.ReportErrorCode;
import com.factory.central.report.domain.ReportException;
import com.factory.central.report.persistence.ReportJdbcRepository;
import com.factory.central.report.persistence.ReportJdbcRepository.SiteBrandingRow;
import com.factory.central.report.storage.ReportBrandingStorage;
import com.factory.central.report.web.dto.ReportWebDtos.SiteBrandingLogoResponse;
import com.factory.central.report.web.dto.ReportWebDtos.SiteBrandingResponse;
import com.factory.central.report.web.dto.ReportWebDtos.SiteBrandingUpdateRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Service
public class SiteBrandingService {

    private final ReportJdbcRepository repository;
    private final RegistryScopeLookup scopeLookup;
    private final ReportBrandingStorage storage;
    private final ReportLogoValidator logoValidator;
    private final ReportIdGenerator idGenerator;
    private final ReportProperties properties;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public SiteBrandingService(
            ReportJdbcRepository repository,
            RegistryScopeLookup scopeLookup,
            ReportBrandingStorage storage,
            ReportLogoValidator logoValidator,
            ReportIdGenerator idGenerator,
            ReportProperties properties,
            TransactionTemplate transactionTemplate,
            Clock clock) {
        this.repository = repository;
        this.scopeLookup = scopeLookup;
        this.storage = storage;
        this.logoValidator = logoValidator;
        this.idGenerator = idGenerator;
        this.properties = properties;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    public SiteBrandingResponse get(String siteId) {
        SiteScopeInfo site = requireSite(siteId);
        Optional<SiteBrandingRow> branding = repository.findBranding(siteId);
        String plantName = branding.map(SiteBrandingRow::plantDisplayName).orElse(null);
        if (plantName == null || plantName.isBlank()) {
            plantName = site.siteName();
        }
        boolean logo = branding.map(b -> b.logoObjectKey() != null).orElse(false);
        String ct = branding.map(SiteBrandingRow::logoContentType).orElse(null);
        Instant updated = branding.map(SiteBrandingRow::updatedAt).orElse(null);
        return new SiteBrandingResponse(
                siteId,
                plantName,
                branding.map(SiteBrandingRow::plantDisplayName).orElse(null),
                logo,
                ct,
                updated);
    }

    public SiteBrandingResponse update(String siteId, SiteBrandingUpdateRequest request, String actorId) {
        requireSite(siteId);
        Instant now = clock.instant();
        String plant = request.plantDisplayName() == null || request.plantDisplayName().isBlank()
                ? null
                : request.plantDisplayName().trim();
        transactionTemplate.executeWithoutResult(status -> {
            repository.ensureBrandingRow(siteId);
            repository.updateBrandingPlant(siteId, plant, actorId, now);
        });
        return get(siteId);
    }

    public SiteBrandingLogoResponse uploadLogo(String siteId, MultipartFile file, String actorId) {
        requireSite(siteId);
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (Exception ex) {
            throw new ReportException(ReportErrorCode.LOGO_INVALID, "Failed to read upload", HttpStatus.BAD_REQUEST);
        }
        if (bytes.length > properties.getMaxLogoBytes()) {
            throw new ReportException(ReportErrorCode.LOGO_TOO_LARGE, "Logo too large", HttpStatus.PAYLOAD_TOO_LARGE);
        }
        ReportLogoValidator.ValidatedLogo validated =
                logoValidator.validate(bytes, file.getContentType());
        var fileId = idGenerator.newId();
        String newKey = ReportBrandingStorage.brandingKey(siteId, fileId, validated.fileExt());
        storage.putObject(newKey, validated.bytes(), validated.mediaType());
        Instant now = clock.instant();
        try {
            String priorKey = transactionTemplate.execute(status -> {
                repository.ensureBrandingRow(siteId);
                String prior = repository.lockBrandingLogoKey(siteId).orElse(null);
                repository.updateBrandingLogo(siteId, newKey, validated.mediaType(), validated.bytes().length, actorId, now);
                return prior;
            });
            if (priorKey != null && !priorKey.equals(newKey)) {
                scheduleDelete(priorKey);
            }
        } catch (RuntimeException ex) {
            storage.deleteQuietly(newKey);
            throw ex;
        }
        return new SiteBrandingLogoResponse(siteId, validated.mediaType(), validated.bytes().length, now);
    }

    public void deleteLogo(String siteId, String actorId) {
        requireSite(siteId);
        Instant now = clock.instant();
        String prior = transactionTemplate.execute(status -> {
            Optional<String> priorOpt = repository.lockBrandingLogoKey(siteId);
            if (priorOpt.isEmpty()) {
                return null;
            }
            repository.clearBrandingLogo(siteId, actorId, now);
            return priorOpt.orElse(null);
        });
        if (prior != null) {
            scheduleDelete(prior);
        }
    }

    public Optional<byte[]> logoBytes(String siteId) {
        requireSite(siteId);
        return repository.findBranding(siteId)
                .flatMap(b -> b.logoObjectKey() == null ? Optional.empty() : storage.getObject(b.logoObjectKey()));
    }

    public Optional<String> logoContentType(String siteId) {
        return repository.findBranding(siteId).map(SiteBrandingRow::logoContentType);
    }

    private SiteScopeInfo requireSite(String siteId) {
        return scopeLookup
                .findSite(siteId)
                .orElseThrow(() -> new ReportException(ReportErrorCode.SITE_NOT_FOUND, "Site not found", HttpStatus.NOT_FOUND));
    }

    private void scheduleDelete(String key) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                storage.deleteQuietly(key);
            }
        });
    }
}