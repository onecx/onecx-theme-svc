package org.tkit.onecx.theme.domain.models;

import jakarta.persistence.*;

import org.hibernate.annotations.TenantId;
import org.tkit.quarkus.jpa.models.TraceableEntity;

import lombok.Getter;
import lombok.Setter;

@Entity
@Getter
@Setter
@Table(name = "ICON", uniqueConstraints = {
        @UniqueConstraint(name = "UC_ICON_NAME_PREFIX", columnNames = { "NAME", "PREFIX", "REF_ID", "TENANT_ID" })
}, indexes = { @Index(columnList = "PREFIX, REF_ID, TENANT_ID", name = "IDX_ICON_PREFIX") })
@SuppressWarnings("squid:S2160")
public class Icon extends TraceableEntity {

    @TenantId
    @Column(name = "TENANT_ID")
    private String tenantId;

    @Column(name = "REF_ID")
    private String refId;

    @Column(name = "NAME")
    private String name;

    @Column(name = "TYPE")
    private String type;

    @Column(name = "BODY", columnDefinition = "TEXT")
    private String body;

    @Column(name = "PARENT")
    private String parent;

    // weak reference to the iconset: prefix of the iconset, independent of its existence
    @Column(name = "PREFIX")
    private String prefix;

    // version of the iconset on creation
    @Column(name = "VERSION")
    private String version;

    @Column(name = "LOCKED", nullable = false, columnDefinition = "boolean default false")
    private boolean locked;

    @Column(name = "WIDTH")
    private Double width;

    @Column(name = "HEIGHT")
    private Double height;
}
