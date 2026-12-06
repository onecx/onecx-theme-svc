package org.tkit.onecx.theme.domain.daos;

import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.mockito.Mockito;
import org.tkit.onecx.theme.test.AbstractTest;
import org.tkit.quarkus.jpa.exceptions.DAOException;

import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
class IconSetDAOTest extends AbstractTest {

    @Inject
    IconSetDAO dao;

    @InjectMock
    EntityManager em;

    @BeforeEach
    void beforeAll() {
        Mockito.when(em.getCriteriaBuilder()).thenThrow(new RuntimeException("Test technical error exception"));
    }

    @Test
    void methodExceptionTests() {
        methodExceptionTests(() -> dao.findByRefId(null),
                IconSetDAO.ErrorKeys.ERROR_FIND_ICONSET_BY_REFID);
        methodExceptionTests(() -> dao.findByPrefixAndRefId(null, null),
                IconSetDAO.ErrorKeys.ERROR_FIND_ICONSET_BY_REFID_AND_PREFIX);
        methodExceptionTests(() -> dao.findOptionalByPrefixAndRefId(null, null),
                IconSetDAO.ErrorKeys.ERROR_FIND_ICONSET_BY_REFID_AND_PREFIX);
        methodExceptionTests(() -> dao.deleteQueryByRefId(null),
                IconSetDAO.ErrorKeys.FAILED_TO_DELETE_BY_REF_ID_QUERY);
    }

    void methodExceptionTests(Executable fn, Enum<?> key) {
        var exc = Assertions.assertThrows(DAOException.class, fn);
        Assertions.assertEquals(key, exc.key);
    }

}
