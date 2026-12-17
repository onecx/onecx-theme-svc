package org.tkit.onecx.theme.rs.internal.mappers;

import java.util.List;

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
public interface IconMapper {
    List<IconDTO> mapList(List<Icon> icons);

    IconDTO map(Icon icon);

    default GetIconSetsResponseDTO mapIconSets(List<IconSet> iconSets) {
        GetIconSetsResponseDTO response = new GetIconSetsResponseDTO();
        response.setIconSets(iconSets.stream().map(this::map).toList());
        return response;
    }

    @Mapping(target = "info", qualifiedByName = "infoToObject")
    IconSetDTO map(IconSet iconSet);

    @Named("infoToObject")
    default Object infoToObject(String info) {
        if (info == null) {
            return null;
        }
        try {
            return new ObjectMapper().readValue(info, Object.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("The stored iconset info is not valid JSON", e);
        }
    }

    @BeanMapping(ignoreByDefault = true, nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "modificationCount")
    @Mapping(target = "name")
    @Mapping(target = "type")
    @Mapping(target = "prefix")
    @Mapping(target = "version")
    @Mapping(target = "locked")
    @Mapping(target = "parent")
    void update(UpdateIconDTO updateIconDTO, @MappingTarget Icon icon);

}
