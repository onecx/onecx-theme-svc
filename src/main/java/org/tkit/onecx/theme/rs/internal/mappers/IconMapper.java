package org.tkit.onecx.theme.rs.internal.mappers;

import java.util.List;

import jakarta.inject.Inject;

import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.Named;
import org.mapstruct.NullValuePropertyMappingStrategy;
import org.tkit.onecx.theme.domain.models.Icon;
import org.tkit.onecx.theme.domain.models.IconSet;
import org.tkit.quarkus.rs.mappers.OffsetDateTimeMapper;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import gen.org.tkit.onecx.theme.rs.icon.internal.model.GetIconSetsResponseDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconSetDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.UpdateIconDTO;

@Mapper(uses = OffsetDateTimeMapper.class)
public abstract class IconMapper {

    @Inject
    ObjectMapper objectMapper;

    public abstract List<IconDTO> mapList(List<Icon> icons);

    public abstract IconDTO map(Icon icon);

    public GetIconSetsResponseDTO mapIconSets(List<IconSet> iconSets) {
        GetIconSetsResponseDTO response = new GetIconSetsResponseDTO();
        response.setIconSets(iconSets.stream().map(this::map).toList());
        return response;
    }

    @Mapping(target = "info", qualifiedByName = "jsonToObject")
    public abstract IconSetDTO map(IconSet iconSet);

    @BeanMapping(ignoreByDefault = true, nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "modificationCount")
    @Mapping(target = "name")
    @Mapping(target = "type")
    @Mapping(target = "prefix")
    @Mapping(target = "version")
    @Mapping(target = "locked")
    @Mapping(target = "parent")
    public abstract void update(UpdateIconDTO updateIconDTO, @MappingTarget Icon icon);

    /** The JSON of the stored iconset info as object, null if the info is empty or invalid. */
    @Named("jsonToObject")
    protected Object jsonToObject(String json) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.readTree(json);
        } catch (JsonProcessingException e) {
            return null;
        }
    }

}
