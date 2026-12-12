package org.tkit.onecx.theme.domain.models;

import java.time.LocalDateTime;

import jakarta.persistence.*;

import org.hibernate.annotations.TenantId;
import org.tkit.quarkus.jpa.models.TraceableEntity;

import lombok.Getter;
import lombok.Setter;

@Entity
@Getter
@Setter
@Table(name = "ICON_SET", uniqueConstraints = {
        @UniqueConstraint(name = "ICON_SET_PREFIX", columnNames = { "PREFIX", "REF_ID", "TENANT_ID" })
})
@SuppressWarnings("squid:S2160")
public class IconSet extends TraceableEntity {

    @TenantId
    @Column(name = "TENANT_ID")
    private String tenantId;

    @Column(name = "NAME")
    private String name;

    @Column(name = "REF_ID")
    private String refId;

    @Column(name = "PREFIX")
    private String prefix;

    @Column(name = "VERSION")
    private String version;

    @Column(name = "WIDTH")
    private Double width;

    @Column(name = "HEIGHT")
    private Double height;

    @Column(name = "ICON_COUNT")
    private Integer iconCount;

    @Column(name = "SOURCE_URL")
    private String sourceUrl;

    @Column(name = "IMPORTDATE")
    private LocalDateTime importDate;

    /** The "info" part of the imported iconset data in JSON format. */
    @Convert(converter = Utf8BytesConverter.class)
    @Column(name = "INFO", columnDefinition = "BYTEA")
    private String info;
}
