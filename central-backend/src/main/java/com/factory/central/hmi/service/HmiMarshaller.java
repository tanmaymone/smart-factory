package com.factory.central.hmi.service;

import com.factory.central.hmi.ast.HmiElement;
import com.factory.central.hmi.ast.HmiJsonCodec;
import com.factory.central.hmi.domain.HmiVersionStatus;
import com.factory.central.hmi.persistence.HmiScreenRow;
import com.factory.central.hmi.persistence.HmiVersionRow;
import com.factory.central.hmi.persistence.HmiJdbcRepository;
import com.factory.central.hmi.web.dto.HmiDtos;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class HmiMarshaller {

    private final HmiJsonCodec jsonCodec;
    private final HmiJdbcRepository repository;

    public HmiMarshaller(HmiJsonCodec jsonCodec, HmiJdbcRepository repository) {
        this.jsonCodec = jsonCodec;
        this.repository = repository;
    }

    public HmiDtos.HmiScreenResponse toScreenResponse(HmiScreenRow row) {
        Integer published = repository.findPublishedVersionNumber(row.id());
        return new HmiDtos.HmiScreenResponse(
                row.id(),
                row.siteId(),
                row.lineId(),
                row.screenCode(),
                row.name(),
                row.isDefault(),
                row.ownerActorId(),
                row.createdAt(),
                row.updatedAt(),
                published);
    }

    public HmiDtos.HmiVersionResponse toVersionResponse(HmiVersionRow row) {
        List<HmiElement> elements = jsonCodec.readElements(row.elementsJson());
        boolean hasBg = row.backgroundObjectKey() != null;
        return new HmiDtos.HmiVersionResponse(
                row.id(),
                row.screenId(),
                row.versionNumber(),
                row.status(),
                row.revision(),
                row.canvasWidth(),
                row.canvasHeight(),
                hasBg,
                row.backgroundContentType(),
                elements,
                row.referencedTagCodes(),
                row.configHash(),
                row.ownerActorId(),
                row.createdBy(),
                row.publishedBy(),
                row.createdAt(),
                row.publishedAt());
    }
}