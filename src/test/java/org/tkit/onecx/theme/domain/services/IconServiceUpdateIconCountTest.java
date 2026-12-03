package org.tkit.onecx.theme.domain.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.tkit.onecx.theme.domain.daos.IconDAO;
import org.tkit.onecx.theme.domain.daos.IconSetDAO;
import org.tkit.onecx.theme.domain.models.Icon;
import org.tkit.onecx.theme.domain.models.IconSet;
import org.tkit.onecx.theme.test.AbstractTest;

import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;

/**
 * Covers the icon count maintenance of {@link IconService#updateIconCount(String, String)} and the updateIcon branches
 * around it. The count results for the existing iconsets are covered by IconRestControllerUpdateTest over the REST API.
 */
@QuarkusTest
class IconServiceUpdateIconCountTest extends AbstractTest {

    @Inject
    IconService service;

    @InjectMock
    IconDAO iconDAO;

    @InjectMock
    IconSetDAO iconSetDAO;

    private IconSet iconSet;

    @BeforeEach
    void beforeEach() {
        iconSet = new IconSet();
        iconSet.setPrefix("mdi");
        iconSet.setRefId("testRef");
    }

    @Test
    void updateIconCount_nullPrefix_isIgnored_Test() {
        service.updateIconCount("testRef", null);

        verifyNoInteractions(iconSetDAO, iconDAO);
    }

    @Test
    void updateIconCount_missingIconSet_doesNothing_Test() {
        when(iconSetDAO.findOptionalByPrefixAndRefId("unknown", "testRef")).thenReturn(null);

        service.updateIconCount("testRef", "unknown");

        verify(iconSetDAO).findOptionalByPrefixAndRefId("unknown", "testRef");
        verifyNoInteractions(iconDAO);
    }

    @Test
    void updateIconCount_existingIconSet_updatesTheCount_Test() {
        when(iconSetDAO.findOptionalByPrefixAndRefId("mdi", "testRef")).thenReturn(iconSet);
        when(iconDAO.countByRefIdAndPrefix("testRef", "mdi")).thenReturn(3);

        service.updateIconCount("testRef", "mdi");

        var captor = ArgumentCaptor.forClass(IconSet.class);
        verify(iconSetDAO).update(captor.capture());
        assertThat(captor.getValue().getIconCount()).isEqualTo(3);
        verify(iconDAO).countByRefIdAndPrefix("testRef", "mdi");
    }

    @Test
    void updateIcon_prefixUnchanged_skipsTheIconCountUpdate_Test() {
        var icon = new Icon();
        icon.setRefId("testRef");
        icon.setPrefix("mdi");

        service.updateIcon(icon, "mdi");

        verify(iconDAO).update(icon);
        verifyNoInteractions(iconSetDAO);
    }

    @Test
    void updateIcon_prefixChanged_updatesTheOldCountOnlyWhenTheIconSetExists_Test() {
        var icon = new Icon();
        icon.setRefId("testRef");
        icon.setPrefix("fa");
        when(iconSetDAO.findOptionalByPrefixAndRefId("mdi", "testRef")).thenReturn(iconSet);
        when(iconSetDAO.findOptionalByPrefixAndRefId("fa", "testRef")).thenReturn(null);
        when(iconDAO.countByRefIdAndPrefix("testRef", "mdi")).thenReturn(2);

        service.updateIcon(icon, "mdi");

        verify(iconDAO).update(icon);
        // the icon left mdi, the count of mdi is recalculated
        var captor = ArgumentCaptor.forClass(IconSet.class);
        verify(iconSetDAO).update(captor.capture());
        assertThat(captor.getValue().getIconCount()).isEqualTo(2);
        // the iconset fa does not exist yet, nothing to update there
        verify(iconSetDAO).findOptionalByPrefixAndRefId("mdi", "testRef");
        verify(iconSetDAO).findOptionalByPrefixAndRefId("fa", "testRef");
        verify(iconDAO, never()).countByRefIdAndPrefix("testRef", "fa");
    }
}
