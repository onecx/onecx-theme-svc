package org.tkit.onecx.theme.rs.internal.controllers;

import java.io.IOException;
import java.util.HashSet;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.OptimisticLockException;
import jakarta.validation.ConstraintViolationException;
import jakarta.ws.rs.core.Response;

import org.jboss.resteasy.reactive.RestResponse;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;
import org.tkit.onecx.theme.domain.daos.IconDAO;
import org.tkit.onecx.theme.domain.daos.IconSetDAO;
import org.tkit.onecx.theme.domain.services.IconService;
import org.tkit.onecx.theme.rs.internal.mappers.ExceptionMapper;
import org.tkit.onecx.theme.rs.internal.mappers.IconMapper;
import org.tkit.quarkus.jpa.exceptions.ConstraintException;
import org.tkit.quarkus.log.cdi.LogService;

import gen.org.tkit.onecx.theme.rs.icon.internal.IconsInternalApi;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.DeleteIconSetResponseDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconCriteriaDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconListResponseDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.ImportIconSetRequestDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.UpdateIconDTO;
import gen.org.tkit.onecx.theme.rs.internal.model.ProblemDetailResponseDTO;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@LogService
@ApplicationScoped
public class IconRestController implements IconsInternalApi {

    @Inject
    IconService iconService;

    @Inject
    IconDAO iconDAO;

    @Inject
    IconSetDAO iconSetDAO;

    @Inject
    IconMapper iconMapper;

    @Inject
    ExceptionMapper exceptionMapper;

    @Override
    public Response uploadIconSet(String refId, byte[] body) {
        try {
            iconService.createIcons(body, refId);
        } catch (IOException e) {
            log.error("Error uploading icon set for refId {}: {}", refId, e.getMessage());
            return Response.status(Response.Status.BAD_REQUEST).build();
        }
        return Response.status(Response.Status.CREATED).build();
    }

    @Override
    public Response importIconSetByUrl(String refId, ImportIconSetRequestDTO importIconSetRequestDTO) {
        try {
            var iconSet = iconService.importIconSet(refId, importIconSetRequestDTO.getUrl());
            return Response.status(Response.Status.OK).entity(iconMapper.map(iconSet)).build();
        } catch (IOException e) {
            log.error("Error importing icon set for refId {} from '{}': {}", refId,
                    importIconSetRequestDTO.getUrl(), e.getMessage());
            return Response.status(Response.Status.BAD_REQUEST).build();
        }
    }

    @Override
    public Response reloadIconSet(String refId) {
        try {
            return iconService.reloadIconSet(refId)
                    .map(iconSet -> Response.ok(iconMapper.map(iconSet)).build())
                    .orElseGet(() -> Response.status(Response.Status.NOT_FOUND).build());
        } catch (IOException e) {
            log.error("Error reloading icon set for refId {}: {}", refId, e.getMessage());
            return Response.status(Response.Status.BAD_REQUEST).build();
        }
    }

    @Override
    public Response deleteIconSetByRefIdAndPrefix(String refId, String prefix) {
        var remaining = iconService.deleteIconSetByRefIdAndPrefix(refId, prefix);
        if (remaining.isEmpty()) {
            return Response.status(Response.Status.NO_CONTENT).build();
        }
        var response = new DeleteIconSetResponseDTO();
        response.setDeleted(false);
        response.setErrorCode(IconService.ErrorKeys.ICONSET_CONTAINS_LOCKED_ICONS.name());
        response.setResource(iconMapper.map(remaining.get()));
        return Response.ok(response).build();
    }

    @Override
    public Response findIconSetsByRefId(String refId) {
        var iconSets = iconSetDAO.findByRefId(refId);
        return Response.status(Response.Status.OK).entity(iconMapper.mapIconSets(iconSets)).build();
    }

    @Override
    public Response findIconsByCriteria(String refId, IconCriteriaDTO iconCriteriaDTO) {
        var icons = iconDAO
                .findIconsByRefIdPrefixAndNames(refId, iconCriteriaDTO.getPrefix(),
                        new HashSet<>(iconCriteriaDTO.getNames()),
                        iconCriteriaDTO.getLocked())
                .toList();
        icons = iconService.resolveAliases(icons);

        IconListResponseDTO res = new IconListResponseDTO();
        res.setIcons(iconMapper.mapList(icons));
        return Response.ok(res).build();
    }

    @Override
    public Response updateIcon(String refId, String id, UpdateIconDTO updateIconDTO) {
        var icon = iconDAO.findById(id);
        if (icon == null || !refId.equals(icon.getRefId())) {
            return Response.status(Response.Status.NOT_FOUND).build();
        }
        var previousPrefix = icon.getPrefix();
        iconMapper.update(updateIconDTO, icon);
        iconService.updateIcon(icon, previousPrefix);
        return Response.noContent().build();
    }

    @Override
    public Response deleteIcon(String refId, String id) {
        var icon = iconDAO.findById(id);
        if (icon == null || !refId.equals(icon.getRefId())) {
            return Response.status(Response.Status.NOT_FOUND).build();
        }
        iconService.deleteIcon(icon);
        return Response.noContent().build();
    }

    @ServerExceptionMapper
    public RestResponse<ProblemDetailResponseDTO> exception(ConstraintException ex) {
        return exceptionMapper.exception(ex);
    }

    @ServerExceptionMapper
    public RestResponse<ProblemDetailResponseDTO> optimisticLockException(OptimisticLockException ex) {
        return exceptionMapper.optimisticLock(ex);
    }

    @ServerExceptionMapper
    public RestResponse<ProblemDetailResponseDTO> constraint(ConstraintViolationException ex) {
        return exceptionMapper.constraint(ex);
    }
}
